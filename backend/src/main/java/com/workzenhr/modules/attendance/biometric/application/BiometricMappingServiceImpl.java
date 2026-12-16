package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvResult;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest;
import com.workzenhr.modules.attendance.biometric.domain.BiometricEmployeeMapping;
import com.workzenhr.modules.attendance.biometric.domain.MappingSource;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricEmployeeMappingRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeIdentificationPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employee mapping (Wave BF): device code -> Workzen employee, with history.
 *
 * <p>Rules: manual upsert resolves the employee strictly inside the actor
 * tenant (cross-tenant ids never resolve); reassignment closes the open row
 * and opens a new one (audit trail); CSV rows are validated one by one —
 * intra-batch duplicates, unknown employee codes and blank codes/fields
 * become reported errors, valid rows still import (partial success is
 * explicit in the result, never silent).
 */
@Service
@Transactional
public class BiometricMappingServiceImpl implements BiometricMappingService {

    private final BiometricEmployeeMappingRepository mappingRepository;
    private final BiometricDeviceRepository deviceRepository;
    private final EmployeeIdentificationPort identificationPort;
    private final EmployeeDirectoryPort directoryPort;
    private final TenantAuditPort tenantAuditPort;
    private final Clock clock;

    public BiometricMappingServiceImpl(
            BiometricEmployeeMappingRepository mappingRepository,
            BiometricDeviceRepository deviceRepository,
            EmployeeIdentificationPort identificationPort,
            EmployeeDirectoryPort directoryPort,
            TenantAuditPort tenantAuditPort,
            Clock clock) {
        this.mappingRepository = Objects.requireNonNull(mappingRepository);
        this.deviceRepository = Objects.requireNonNull(deviceRepository);
        this.identificationPort = Objects.requireNonNull(identificationPort);
        this.directoryPort = Objects.requireNonNull(directoryPort);
        this.tenantAuditPort = Objects.requireNonNull(tenantAuditPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MappingDto> listMappings(BiometricActorContext context, String deviceId) {
        String tenantId = requireTenantId(context);
        requireDevice(tenantId, deviceId);
        List<BiometricEmployeeMapping> rows =
                mappingRepository.findByTenantIdAndDeviceIdOrderByDeviceEmployeeCodeAsc(tenantId, deviceId.trim());
        return rows.stream().map(row -> toDto(tenantId, row)).toList();
    }

    @Override
    public MappingDto upsertMapping(BiometricActorContext context, MappingUpsertRequest request) {
        String tenantId = requireTenantId(context);
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Mapping payload is required.");
        }
        String deviceId = requireDevice(tenantId, request.deviceId()).getId();
        String code = requireCode(request.deviceEmployeeCode());
        String employeeId = resolveEmployeeId(tenantId, request.employeeId());
        BiometricEmployeeMapping saved = applyMapping(tenantId, deviceId, code, employeeId,
                MappingSource.MANUAL, blankToNull(request.note()));
        audit(context, "biometric.mapping.upsert", saved.getId(),
                "Mapped device code " + code + " to employee " + employeeId + ".");
        return toDto(tenantId, saved);
    }

    @Override
    public MappingCsvResult importCsv(BiometricActorContext context, MappingCsvRequest request) {
        String tenantId = requireTenantId(context);
        if (request == null || request.rows() == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "CSV rows are required.");
        }
        String deviceId = requireDevice(tenantId, request.deviceId()).getId();
        List<String> errors = new ArrayList<>();
        List<MappingDto> applied = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int line = 0;
        for (MappingCsvRequest.MappingCsvRow row : request.rows()) {
            line++;
            if (row == null || row.deviceEmployeeCode() == null || row.deviceEmployeeCode().isBlank()) {
                errors.add("Row " + line + ": deviceEmployeeCode is blank.");
                continue;
            }
            if (row.employeeCode() == null || row.employeeCode().isBlank()) {
                errors.add("Row " + line + ": employeeCode is blank.");
                continue;
            }
            String code = row.deviceEmployeeCode().trim();
            if (!seen.add(code)) {
                errors.add("Row " + line + ": duplicate deviceEmployeeCode '" + code + "' in this import.");
                continue;
            }
            Optional<String> employeeId = identificationPort.findIdByTenantIdAndEmployeeCode(
                    tenantId, row.employeeCode().trim());
            if (employeeId.isEmpty()) {
                errors.add("Row " + line + ": unknown employeeCode '" + row.employeeCode().trim() + "'.");
                continue;
            }
            BiometricEmployeeMapping saved = applyMapping(tenantId, deviceId, code, employeeId.get(),
                    MappingSource.CSV, blankToNull(row.note()));
            applied.add(toDto(tenantId, saved));
        }
        audit(context, "biometric.mapping.csv_import", deviceId,
                "CSV mapping import for device " + deviceId + ": " + applied.size()
                        + " applied, " + errors.size() + " rejected.");
        return new MappingCsvResult(applied.size(), List.copyOf(errors), List.copyOf(applied));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MappingDto> mappingHistory(
            BiometricActorContext context, String deviceId, String deviceEmployeeCode) {
        String tenantId = requireTenantId(context);
        String id = requireDevice(tenantId, deviceId).getId();
        String code = requireCode(deviceEmployeeCode);
        return mappingRepository
                .findByTenantIdAndDeviceIdAndDeviceEmployeeCodeOrderByValidFromDesc(tenantId, id, code)
                .stream()
                .map(row -> toDto(tenantId, row))
                .toList();
    }

    @Override
    public void removeMapping(BiometricActorContext context, String deviceId, String deviceEmployeeCode) {
        String tenantId = requireTenantId(context);
        String id = requireDevice(tenantId, deviceId).getId();
        String code = requireCode(deviceEmployeeCode);
        BiometricEmployeeMapping current = mappingRepository
                .findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(tenantId, id, code)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "No current mapping found."));
        Instant now = clock.instant();
        current.setValidTo(now);
        current.setUpdatedAt(now);
        mappingRepository.save(current);
        audit(context, "biometric.mapping.removed", current.getId(),
                "Removed mapping for device code " + code + ".");
    }

    // -- internals -------------------------------------------------------------

    /** Close-then-open reassignment preserving history (idempotent for same employee). */
    private BiometricEmployeeMapping applyMapping(
            String tenantId, String deviceId, String code, String employeeId,
            MappingSource source, String note) {
        Instant now = clock.instant();
        Optional<BiometricEmployeeMapping> current = mappingRepository
                .findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(tenantId, deviceId, code);
        if (current.isPresent() && employeeId.equals(current.get().getEmployeeId())) {
            return current.get();
        }
        if (current.isPresent()) {
            BiometricEmployeeMapping previous = current.get();
            previous.setValidTo(now);
            previous.setUpdatedAt(now);
            mappingRepository.save(previous);
        }
        BiometricEmployeeMapping row = new BiometricEmployeeMapping(tenantId, deviceId, code, employeeId);
        row.setSource(source);
        row.setValidFrom(now);
        row.setNote(note);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        return mappingRepository.save(row);
    }

    /** Resolves an employee id strictly inside the tenant (never cross-tenant). */
    private String resolveEmployeeId(String tenantId, String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "employeeId is required.");
        }
        String trimmed = employeeId.trim();
        Map<String, EmployeeDirectoryPort.EmployeeSummary> summaries =
                directoryPort.summariesById(tenantId, List.of(trimmed));
        if (!summaries.containsKey(trimmed)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Employee not found in this workspace.");
        }
        return trimmed;
    }

    private com.workzenhr.modules.attendance.biometric.domain.BiometricDevice requireDevice(
            String tenantId, String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "deviceId is required.");
        }
        return deviceRepository.findByIdAndTenantId(deviceId.trim(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Biometric device not found."));
    }

    private MappingDto toDto(String tenantId, BiometricEmployeeMapping row) {
        Map<String, EmployeeDirectoryPort.EmployeeSummary> summaries =
                directoryPort.summariesById(tenantId, List.of(row.getEmployeeId()));
        EmployeeDirectoryPort.EmployeeSummary summary = summaries.get(row.getEmployeeId());
        return MappingDto.from(row,
                summary == null ? null : summary.displayName(),
                summary == null ? null : summary.employeeCode());
    }

    private void audit(BiometricActorContext context, String action, String entityId, String summary) {
        tenantAuditPort.write(context.tenantId(), context.actorEmail(), context.actorRole(),
                action, "BIOMETRIC_MAPPING", entityId, summary, null);
    }

    private static String requireCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "deviceEmployeeCode is required.");
        }
        return code.trim();
    }

    private static String requireTenantId(BiometricActorContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return context.tenantId().trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
