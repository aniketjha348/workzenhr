package com.workzenhr.modules.attendance.biometric.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.application.AttendanceShiftCalculator;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.AttendanceEventDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchResponseDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestResultDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricAttendanceEvent;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.DeviceStatus;
import com.workzenhr.modules.attendance.biometric.domain.EventStatus;
import com.workzenhr.modules.attendance.biometric.domain.PunchKind;
import com.workzenhr.modules.attendance.biometric.domain.PunchPolicy;
import com.workzenhr.modules.attendance.biometric.domain.BiometricRawEvent;
import com.workzenhr.modules.attendance.biometric.domain.BiometricSyncCheckpoint;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricAttendanceEventRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricEmployeeMappingRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricRawEventRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricSyncCheckpointRepository;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.platform.tenant.EmployeeIdentificationPort;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Canonical ingestion pipeline (Wave BF): authenticate (machine context) ->
 * validate/normalize -> dedup -> raw persist -> normalized row -> employee
 * mapping resolve -> attendance application via the EXISTING calculator +
 * atomic claims (source {@code BIOMETRIC}). Approved/locked or
 * correction-owned records are never overwritten: they become CONFLICT rows
 * for the correction workflow instead.
 *
 * <p>One transaction per batch. A device-binding violation (event targets a
 * device of another tenant/connector) rejects the whole batch loudly;
 * per-event validation failures are recorded as FAILED rows and the batch
 * continues (poison-event isolation). Tenant/connector come ONLY from the
 * machine context (token-derived), never from the payload.
 */
@Service
@Transactional
public class BiometricEventServiceImpl implements BiometricEventService {

    private static final String SOURCE_BIOMETRIC = "BIOMETRIC";
    private static final int MAX_BATCH_SIZE = 500;
    private static final int MAX_ERROR_LENGTH = 500;

    private final BiometricDeviceRepository deviceRepository;
    private final BiometricConnectorRepository connectorRepository;
    private final BiometricConnectorDeviceRepository connectorDeviceRepository;
    private final BiometricRawEventRepository rawEventRepository;
    private final BiometricAttendanceEventRepository attendanceEventRepository;
    private final BiometricEmployeeMappingRepository mappingRepository;
    private final BiometricSyncCheckpointRepository checkpointRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final ShiftRepository shiftRepository;
    private final EmployeeIdentificationPort identificationPort;
    private final TenantProfilePort tenantProfilePort;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public BiometricEventServiceImpl(
            BiometricDeviceRepository deviceRepository,
            BiometricConnectorRepository connectorRepository,
            BiometricConnectorDeviceRepository connectorDeviceRepository,
            BiometricRawEventRepository rawEventRepository,
            BiometricAttendanceEventRepository attendanceEventRepository,
            BiometricEmployeeMappingRepository mappingRepository,
            BiometricSyncCheckpointRepository checkpointRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            ShiftRepository shiftRepository,
            EmployeeIdentificationPort identificationPort,
            TenantProfilePort tenantProfilePort,
            Clock clock) {
        this.deviceRepository = Objects.requireNonNull(deviceRepository);
        this.connectorRepository = Objects.requireNonNull(connectorRepository);
        this.connectorDeviceRepository = Objects.requireNonNull(connectorDeviceRepository);
        this.rawEventRepository = Objects.requireNonNull(rawEventRepository);
        this.attendanceEventRepository = Objects.requireNonNull(attendanceEventRepository);
        this.mappingRepository = Objects.requireNonNull(mappingRepository);
        this.checkpointRepository = Objects.requireNonNull(checkpointRepository);
        this.attendanceRecordRepository = Objects.requireNonNull(attendanceRecordRepository);
        this.shiftRepository = Objects.requireNonNull(shiftRepository);
        this.identificationPort = Objects.requireNonNull(identificationPort);
        this.tenantProfilePort = Objects.requireNonNull(tenantProfilePort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public IngestBatchResponseDto ingestBatch(MachineAuthContext machine, IngestBatchRequest request) {
        MachineAuthContext auth = MachineAuthContext.require(machine);
        String tenantId = auth.tenantId();
        String connectorId = auth.connectorId();
        if (request == null || request.events() == null || request.events().isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "events must be a non-empty list.");
        }
        if (request.events().size() > MAX_BATCH_SIZE) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Batch exceeds maximum size of " + MAX_BATCH_SIZE + ".");
        }

        // Resolve + bind every device FIRST: one foreign device poisons the
        // whole batch loudly instead of landing as silent partial writes.
        List<ResolvedEvent> resolved = new ArrayList<>();
        for (DeviceEventRequest event : request.events()) {
            BiometricDevice device = resolveDevice(tenantId, connectorId, event);
            resolved.add(new ResolvedEvent(device, event));
        }

        List<IngestResultDto> results = new ArrayList<>();
        for (ResolvedEvent item : resolved) {
            results.add(processOne(tenantId, connectorId, item.device(), item.event()));
        }
        touchConnector(connectorId);
        return IngestBatchResponseDto.of(connectorId, results);
    }

    @Override
    public AttendanceEventDto reprocessEvent(BiometricActorContext context, String normalizedEventId) {
        String tenantId = requireTenantId(context);
        BiometricAttendanceEvent event = attendanceEventRepository.findByIdAndTenantId(normalizedEventId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Biometric event not found."));
        BiometricRawEvent raw = rawEventRepository.findByIdAndTenantId(event.getRawEventId(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Raw biometric event not found."));
        BiometricDevice device = deviceRepository.findByIdAndTenantId(event.getDeviceId(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Biometric device not found."));
        applyToAttendance(event, raw, device);
        event.setUpdatedAt(clock.instant());
        BiometricAttendanceEvent saved = attendanceEventRepository.save(event);
        return AttendanceEventDto.from(saved);
    }

    @Override
    public List<String> heartbeat(MachineAuthContext machine, List<String> deviceIds, String connectorVersion) {
        MachineAuthContext auth = MachineAuthContext.require(machine);
        String tenantId = auth.tenantId();
        Instant now = clock.instant();
        BiometricConnector connector = connectorRepository.findByIdAndTenantId(auth.connectorId(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                        "Connector authentication is required."));
        connector.setLastSeenAt(now);
        if (connectorVersion != null && !connectorVersion.isBlank()) {
            connector.setVersion(connectorVersion.trim());
        }
        connector.setUpdatedAt(now);
        connectorRepository.save(connector);

        List<String> touched = new ArrayList<>();
        if (deviceIds != null) {
            for (String deviceId : deviceIds) {
                if (deviceId == null || deviceId.isBlank()) {
                    continue;
                }
                Optional<BiometricDevice> device = deviceRepository.findByIdAndTenantId(deviceId.trim(), tenantId);
                if (device.isPresent() && isBoundToConnector(tenantId, auth.connectorId(), device.get())) {
                    device.get().setLastSeenAt(now);
                    if (device.get().getStatus() == DeviceStatus.REGISTERED
                            || device.get().getStatus() == DeviceStatus.DISCONNECTED) {
                        device.get().setStatus(DeviceStatus.CONNECTED);
                    }
                    device.get().setUpdatedAt(now);
                    deviceRepository.save(device.get());
                    touched.add(device.get().getId());
                }
            }
        }
        return List.copyOf(touched);
    }

    // -- pipeline ---------------------------------------------------------------

    private IngestResultDto processOne(String tenantId, String connectorId, BiometricDevice device,
                                       DeviceEventRequest event) {
        EventNormalizer.NormalizedPunch normalized = EventNormalizer.normalize(
                event.deviceEmployeeCode(), event.occurredAt(), event.eventType(),
                event.verificationMethod(), event.externalEventId(), clock);

        // Dedup first: identical replays must never re-apply, even if the
        // original row ended UNMAPPED/FAILED (reprocess owns those).
        if (normalized.externalEventId() != null) {
            Optional<BiometricRawEvent> existing = rawEventRepository
                    .findByTenantIdAndDeviceIdAndExternalEventId(tenantId, device.getId(), normalized.externalEventId());
            if (existing.isPresent()) {
                return duplicateResult(existing.get(), normalized.externalEventId());
            }
        }
        if (normalized.payloadHash() != null) {
            Optional<BiometricRawEvent> existing = rawEventRepository
                    .findByTenantIdAndDeviceIdAndPayloadHash(tenantId, device.getId(), normalized.payloadHash());
            if (existing.isPresent()) {
                return duplicateResult(existing.get(), normalized.externalEventId());
            }
        }

        Instant now = clock.instant();
        BiometricRawEvent raw = new BiometricRawEvent(
                tenantId, device.getId(), normalized.deviceEmployeeCode(),
                normalized.occurredAt(), normalized.payloadHash());
        raw.setConnectorId(connectorId);
        raw.setExternalEventId(normalized.externalEventId());
        raw.setReceivedAt(now);
        raw.setVerificationMethod(normalized.verificationMethod().name());
        raw.setRawPayload(serialize(event));
        BiometricRawEvent savedRaw;
        try {
            savedRaw = rawEventRepository.saveAndFlush(raw);
        } catch (DataIntegrityViolationException race) {
            // Concurrent identical ingest won the unique backstop: report duplicate.
            return raceDuplicate(tenantId, device.getId(), normalized);
        }

        BiometricAttendanceEvent row = new BiometricAttendanceEvent(
                tenantId, savedRaw.getId(), device.getId(), normalized.deviceEmployeeCode(),
                normalized.occurredAt());
        row.setEventType(normalized.eventType());
        row.setVerificationMethod(normalized.verificationMethod().name());
        row.setCreatedAt(now);
        row.setUpdatedAt(now);

        if (!normalized.isValid()) {
            row.setStatus(EventStatus.FAILED);
            row.setRejectReason(normalized.rejectReason());
            BiometricAttendanceEvent saved = attendanceEventRepository.save(row);
            savedRaw.setNormalizedEventId(saved.getId());
            rawEventRepository.save(savedRaw);
            upsertCheckpoint(tenantId, connectorId, device.getId(), normalized.occurredAt(), false,
                    normalized.rejectReason());
            return IngestResultDto.from(saved, normalized.externalEventId());
        }

        applyToAttendance(row, savedRaw, device);
        BiometricAttendanceEvent saved = attendanceEventRepository.save(row);
        savedRaw.setNormalizedEventId(saved.getId());
        rawEventRepository.save(savedRaw);
        upsertCheckpoint(tenantId, connectorId, device.getId(), normalized.occurredAt(),
                saved.getStatus() == EventStatus.APPLIED, saved.getRejectReason());
        return IngestResultDto.from(saved, normalized.externalEventId());
    }

    /**
     * Mapping resolve + attendance application for one normalized row.
     * Mutates {@code row} status/employee/reason; caller persists.
     */
    private void applyToAttendance(BiometricAttendanceEvent row, BiometricRawEvent raw, BiometricDevice device) {
        String tenantId = row.getTenantId();
        Optional<String> employeeId = resolveEmployeeId(tenantId, device, row.getDeviceEmployeeCode());
        if (employeeId.isEmpty()) {
            row.setEmployeeId(null);
            row.setStatus(EventStatus.UNMAPPED);
            row.setRejectReason("NO_EMPLOYEE_MAPPING");
            row.setAttendanceRecordId(null);
            return;
        }
        String resolvedEmployeeId = employeeId.get();
        row.setEmployeeId(resolvedEmployeeId);

        ZoneId zone = tenantZone(tenantId);
        LocalDateTime punch = LocalDateTime.ofInstant(row.getOccurredAt(), zone);
        Shift shift = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        LocalDate shiftDate = AttendanceShiftCalculator.shiftDateForPunch(punch, shift);

        PunchInterpreter.DayState dayState = dayState(tenantId, resolvedEmployeeId, shiftDate);
        PunchKind effective = PunchInterpreter.interpret(
                row.getEventType(),
                device.getPunchPolicy() == null ? PunchPolicy.FIRST_IN_THEN_OUT : device.getPunchPolicy(),
                dayState);
        if (effective == PunchKind.UNKNOWN) {
            row.setStatus(EventStatus.CONFLICT);
            row.setRejectReason("PUNCH_DIRECTION_UNKNOWN");
            row.setAttendanceRecordId(null);
            return;
        }
        row.setEventType(effective);

        if (effective == PunchKind.CHECK_IN) {
            applyCheckIn(row, tenantId, resolvedEmployeeId, punch, shift, shiftDate, zone);
        } else {
            applyCheckOut(row, tenantId, resolvedEmployeeId, punch, shift);
        }
    }

    private void applyCheckIn(BiometricAttendanceEvent row, String tenantId, String employeeId,
                              LocalDateTime punch, Shift shift, LocalDate shiftDate, ZoneId zone) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), zone);
        AttendanceRecord existing = attendanceRecordRepository
                .findByTenantIdAndEmployeeIdAndDate(tenantId, employeeId, shiftDate).orElse(null);

        if (existing != null && isLocked(existing)) {
            conflict(row, "RECORD_LOCKED_OR_CORRECTION_PENDING", existing.getId());
            return;
        }
        if (existing != null && existing.getCheckIn() != null) {
            conflict(row, "ALREADY_CHECKED_IN", existing.getId());
            return;
        }

        // Open session on another date blocks a new check-in (forgotten punch-out),
        // mirroring PunchServiceImpl's OPEN_SHIFT guard.
        Set<LocalDate> otherDates = new LinkedHashSet<>(List.of(shiftDate.minusDays(1), shiftDate.plusDays(1)));
        otherDates.remove(shiftDate);
        List<AttendanceRecord> openOther = attendanceRecordRepository
                .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                        tenantId, employeeId, otherDates);
        if (!openOther.isEmpty()) {
            conflict(row, "OPEN_SESSION_ON_OTHER_DATE", openOther.get(0).getId());
            return;
        }

        AttendanceShiftCalculator.Facts facts = AttendanceShiftCalculator.attendanceFromShift(shift, punch, null);
        if (existing != null) {
            boolean clearNote = existing.getStatus() == AttendanceStatus.ABSENT
                    || existing.getStatus() == AttendanceStatus.ON_LEAVE
                    || existing.getStatus() == AttendanceStatus.HOLIDAY;
            int claimed = attendanceRecordRepository.claimCheckIn(
                    existing.getId(), tenantId, punch, facts.status(), facts.lateMinutes(),
                    SOURCE_BIOMETRIC, clearNote ? null : existing.getNote(), now);
            if (claimed != 1) {
                conflict(row, "ALREADY_CHECKED_IN", existing.getId());
                return;
            }
            applied(row, existing.getId());
            return;
        }

        AttendanceRecord created = new AttendanceRecord(tenantId, employeeId, shiftDate);
        created.setCheckIn(punch);
        created.setStatus(facts.status());
        created.setLateMinutes(facts.lateMinutes());
        created.setSource(SOURCE_BIOMETRIC);
        created.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), zone));
        created.setUpdatedAt(now);
        try {
            AttendanceRecord saved = attendanceRecordRepository.saveAndFlush(created);
            applied(row, saved == null ? created.getId() : saved.getId());
        } catch (DataIntegrityViolationException race) {
            conflict(row, "ALREADY_CHECKED_IN", null);
        }
    }

    private void applyCheckOut(BiometricAttendanceEvent row, String tenantId, String employeeId,
                               LocalDateTime punch, Shift shift) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), tenantZone(tenantId));
        LocalDate wallDate = punch.toLocalDate();
        Set<LocalDate> candidates = new LinkedHashSet<>(List.of(
                AttendanceShiftCalculator.shiftDateForPunch(punch, shift),
                wallDate, wallDate.minusDays(1)));
        List<AttendanceRecord> rows = attendanceRecordRepository
                .findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(tenantId, employeeId, new ArrayList<>(candidates));

        AttendanceRecord open = null;
        AttendanceRecord closed = null;
        for (AttendanceRecord candidate : rows) {
            if (candidate.getCheckIn() != null && candidate.getCheckOut() == null && open == null) {
                open = candidate;
            }
            if (candidate.getCheckIn() != null && candidate.getCheckOut() != null && closed == null) {
                closed = candidate;
            }
        }
        if (open == null) {
            conflict(row, closed != null ? "DAY_ALREADY_CLOSED" : "NO_OPEN_SESSION",
                    closed == null ? null : closed.getId());
            return;
        }
        if (isLocked(open)) {
            conflict(row, "RECORD_LOCKED_OR_CORRECTION_PENDING", open.getId());
            return;
        }
        AttendanceShiftCalculator.Facts facts =
                AttendanceShiftCalculator.attendanceFromShift(shift, open.getCheckIn(), punch);
        int claimed = attendanceRecordRepository.claimCheckOut(
                open.getId(), tenantId, punch, facts.workedMinutes(), facts.overtimeMinutes(), now);
        if (claimed != 1) {
            conflict(row, "DAY_ALREADY_CLOSED", open.getId());
            return;
        }
        applied(row, open.getId());
    }

    // -- helpers ----------------------------------------------------------------

    private record ResolvedEvent(BiometricDevice device, DeviceEventRequest event) {
    }

    private BiometricDevice resolveDevice(String tenantId, String connectorId, DeviceEventRequest event) {
        if (event == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Event payload is required.");
        }
        BiometricDevice device;
        if (event.deviceId() != null && !event.deviceId().isBlank()) {
            device = deviceRepository.findByIdAndTenantId(event.deviceId().trim(), tenantId)
                    .orElseThrow(() -> new BusinessException(ErrorCodes.FORBIDDEN, 403,
                            "Device is not bound to this connector."));
        } else if (event.serialNumber() != null && !event.serialNumber().isBlank()) {
            device = deviceRepository.findByTenantIdAndSerialNumber(tenantId, event.serialNumber().trim())
                    .orElseThrow(() -> new BusinessException(ErrorCodes.FORBIDDEN, 403,
                            "Device is not bound to this connector."));
        } else {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Each event must carry deviceId or serialNumber.");
        }
        if (device.getStatus() == DeviceStatus.DISABLED) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403, "Device is disabled.");
        }
        if (!isBoundToConnector(tenantId, connectorId, device)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Device is not bound to this connector.");
        }
        return device;
    }

    private boolean isBoundToConnector(String tenantId, String connectorId, BiometricDevice device) {
        if (connectorId != null && connectorId.equals(device.getConnectorId())) {
            return true;
        }
        return connectorDeviceRepository.existsByTenantIdAndConnectorIdAndDeviceId(
                tenantId, connectorId, device.getId());
    }

    private Optional<String> resolveEmployeeId(String tenantId, BiometricDevice device, String deviceCode) {
        Optional<com.workzenhr.modules.attendance.biometric.domain.BiometricEmployeeMapping> current = mappingRepository
                .findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(tenantId, device.getId(), deviceCode);
        if (current.isPresent()) {
            return Optional.ofNullable(current.get().getEmployeeId());
        }
        if (Boolean.TRUE.equals(device.getAutoMapByEmployeeCode())) {
            return identificationPort.findIdByTenantIdAndEmployeeCode(tenantId, deviceCode);
        }
        return Optional.empty();
    }

    private PunchInterpreter.DayState dayState(String tenantId, String employeeId, LocalDate shiftDate) {
        Optional<AttendanceRecord> row = attendanceRecordRepository
                .findByTenantIdAndEmployeeIdAndDate(tenantId, employeeId, shiftDate);
        long prior = attendanceEventRepository.countByTenantIdAndStatusAndEmployeeId(tenantId, EventStatus.APPLIED, employeeId);
        if (row.isEmpty()) {
            return new PunchInterpreter.DayState(false, false, false, prior);
        }
        AttendanceRecord record = row.get();
        boolean hasIn = record.getCheckIn() != null;
        boolean open = hasIn && record.getCheckOut() == null;
        boolean closed = hasIn && record.getCheckOut() != null;
        return new PunchInterpreter.DayState(hasIn, open, closed, prior);
    }

    private ZoneId tenantZone(String tenantId) {
        String timezone = tenantProfilePort.findById(tenantId)
                .map(TenantProfile::timezone)
                .orElse(null);
        return AttendanceShiftCalculator.resolveZone(timezone, clock);
    }

    /** Locked = correction PENDING/APPROVED: biometric events must never overwrite it. */
    private static boolean isLocked(AttendanceRecord record) {
        return record.getCorrectionStatus() == CorrectionStatus.PENDING
                || record.getCorrectionStatus() == CorrectionStatus.APPROVED;
    }

    private void applied(BiometricAttendanceEvent row, String attendanceRecordId) {
        row.setStatus(EventStatus.APPLIED);
        row.setRejectReason(null);
        row.setAttendanceRecordId(attendanceRecordId);
    }

    private void conflict(BiometricAttendanceEvent row, String reason, String attendanceRecordId) {
        row.setStatus(EventStatus.CONFLICT);
        row.setRejectReason(reason);
        row.setAttendanceRecordId(attendanceRecordId);
    }

    private IngestResultDto duplicateResult(BiometricRawEvent existingRaw, String externalEventId) {
        Optional<BiometricAttendanceEvent> existing = existingRaw.getNormalizedEventId() == null
                ? Optional.empty()
                : attendanceEventRepository.findByIdAndTenantId(existingRaw.getNormalizedEventId(), existingRaw.getTenantId());
        return new IngestResultDto(
                existingRaw.getDeviceId(),
                existingRaw.getDeviceEmployeeCode(),
                existingRaw.getOccurredAt(),
                externalEventId != null ? externalEventId : existingRaw.getExternalEventId(),
                EventStatus.DUPLICATE.name(),
                existing.map(BiometricAttendanceEvent::getId).orElse(null),
                existingRaw.getId(),
                existing.map(BiometricAttendanceEvent::getAttendanceRecordId).orElse(null),
                "DUPLICATE_OF_ORIGINAL");
    }

    private IngestResultDto raceDuplicate(String tenantId, String deviceId,
                                          EventNormalizer.NormalizedPunch normalized) {
        if (normalized.externalEventId() != null) {
            Optional<BiometricRawEvent> byExternal = rawEventRepository
                    .findByTenantIdAndDeviceIdAndExternalEventId(tenantId, deviceId, normalized.externalEventId());
            if (byExternal.isPresent()) {
                return duplicateResult(byExternal.get(), normalized.externalEventId());
            }
        }
        Optional<BiometricRawEvent> byHash = rawEventRepository
                .findByTenantIdAndDeviceIdAndPayloadHash(tenantId, deviceId, normalized.payloadHash());
        if (byHash.isPresent()) {
            return duplicateResult(byHash.get(), normalized.externalEventId());
        }
        throw new BusinessException(ErrorCodes.CONFLICT, 409, "Concurrent duplicate ingest.");
    }

    private void upsertCheckpoint(String tenantId, String connectorId, String deviceId,
                                  Instant occurredAt, boolean appliedFlag, String error) {
        Instant now = clock.instant();
        Optional<BiometricSyncCheckpoint> existing = checkpointRepository
                .findByTenantIdAndConnectorIdAndDeviceId(tenantId, connectorId, deviceId);
        BiometricSyncCheckpoint checkpoint = existing.orElseGet(() -> {
            BiometricSyncCheckpoint created = new BiometricSyncCheckpoint(tenantId, connectorId, deviceId);
            created.setCreatedAt(now);
            return created;
        });
        checkpoint.setEventsReceived((checkpoint.getEventsReceived() == null ? 0L : checkpoint.getEventsReceived()) + 1L);
        if (appliedFlag) {
            checkpoint.setEventsApplied((checkpoint.getEventsApplied() == null ? 0L : checkpoint.getEventsApplied()) + 1L);
        }
        if (occurredAt != null && (checkpoint.getLastEventAt() == null || occurredAt.isAfter(checkpoint.getLastEventAt()))) {
            checkpoint.setLastEventAt(occurredAt);
        }
        checkpoint.setLastError(error == null ? null : truncate(error));
        checkpoint.setUpdatedAt(now);
        checkpointRepository.save(checkpoint);

        deviceRepository.findByIdAndTenantId(deviceId, tenantId).ifPresent(device -> {
            device.setLastSyncAt(now);
            device.setLastSeenAt(now);
            if (device.getStatus() == DeviceStatus.REGISTERED || device.getStatus() == DeviceStatus.DISCONNECTED) {
                device.setStatus(DeviceStatus.CONNECTED);
            }
            device.setUpdatedAt(now);
            deviceRepository.save(device);
        });
    }

    private void touchConnector(String connectorId) {
        connectorRepository.findById(connectorId).ifPresent(connector -> {
            Instant now = clock.instant();
            connector.setLastSeenAt(now);
            connector.setUpdatedAt(now);
            connectorRepository.save(connector);
        });
    }

    private String serialize(DeviceEventRequest event) {
        if (event.rawPayload() != null && !event.rawPayload().isBlank()) {
            // Vendor direct-push receivers preserve the exact vendor payload.
            return event.rawPayload();
        }
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            return "{\"deviceEmployeeCode\":\"" + escape(event.deviceEmployeeCode()) + "\"}";
        }
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String truncate(String value) {
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }

    private static String requireTenantId(BiometricActorContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return context.tenantId().trim();
    }
}
