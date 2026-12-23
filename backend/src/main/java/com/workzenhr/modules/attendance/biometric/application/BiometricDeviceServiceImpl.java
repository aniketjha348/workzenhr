package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DevicePatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.TestConnectionDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDeviceModel;
import com.workzenhr.modules.attendance.biometric.domain.DeviceStatus;
import com.workzenhr.modules.attendance.biometric.domain.PunchPolicy;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceModelRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Device CRUD + lifecycle (Wave BF). Tenant always from the session actor;
 * model must exist in the global catalogue; connector (when given) must
 * belong to the same tenant (composite FK is the database backstop).
 */
@Service
@Transactional
public class BiometricDeviceServiceImpl implements BiometricDeviceService {

    private final BiometricDeviceRepository deviceRepository;
    private final BiometricDeviceModelRepository modelRepository;
    private final BiometricConnectorRepository connectorRepository;
    private final BiometricConnectorDeviceRepository connectorDeviceRepository;
    private final TenantAuditPort tenantAuditPort;
    private final Clock clock;

    public BiometricDeviceServiceImpl(
            BiometricDeviceRepository deviceRepository,
            BiometricDeviceModelRepository modelRepository,
            BiometricConnectorRepository connectorRepository,
            BiometricConnectorDeviceRepository connectorDeviceRepository,
            TenantAuditPort tenantAuditPort,
            Clock clock) {
        this.deviceRepository = Objects.requireNonNull(deviceRepository);
        this.modelRepository = Objects.requireNonNull(modelRepository);
        this.connectorRepository = Objects.requireNonNull(connectorRepository);
        this.connectorDeviceRepository = Objects.requireNonNull(connectorDeviceRepository);
        this.tenantAuditPort = Objects.requireNonNull(tenantAuditPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeviceDto> listDevices(BiometricActorContext context) {
        String tenantId = requireTenantId(context);
        Map<String, BiometricDeviceModel> models = modelsById();
        return deviceRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(device -> DeviceDto.from(device, models.get(device.getModelId())))
                .toList();
    }

    @Override
    public DeviceDto createDevice(BiometricActorContext context, DeviceCreateRequest request) {
        String tenantId = requireTenantId(context);
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Device payload is required.");
        }
        String modelId = blankToNull(request.modelId());
        if (modelId == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "modelId is required.");
        }
        BiometricDeviceModel model = modelRepository.findById(modelId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Device model not found."));
        String serial = blankToNull(request.serialNumber());
        if (serial == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "serialNumber is required.");
        }
        if (deviceRepository.existsByTenantIdAndSerialNumber(tenantId, serial)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A device with this serial number already exists in this workspace.");
        }
        String connectorId = blankToNull(request.connectorId());
        if (connectorId != null) {
            requireConnector(tenantId, connectorId);
        }

        BiometricDevice device = new BiometricDevice(tenantId, modelId, serial);
        device.setLabel(blankToNull(request.label()));
        device.setLocationLabel(blankToNull(request.locationLabel()));
        device.setIpAddress(blankToNull(request.ipAddress()));
        device.setPort(request.port());
        device.setConnectorId(connectorId);
        device.setPunchPolicy(parsePolicy(request.punchPolicy()));
        device.setAutoMapByEmployeeCode(Boolean.TRUE.equals(request.autoMapByEmployeeCode()));
        Instant now = clock.instant();
        device.setCreatedAt(now);
        device.setUpdatedAt(now);
        BiometricDevice saved = deviceRepository.save(device);
        if (connectorId != null) {
            link(tenantId, connectorId, saved.getId());
        }
        String vendor = model.getVendor() == null ? "" : model.getVendor().trim();
        String modelName = model.getModel() == null ? "" : model.getModel().trim();
        // The catalogue model may already start with the vendor (e.g. "eSSL ..."):
        // never render "eSSL eSSL".
        String modelLabel = modelName.toLowerCase(java.util.Locale.ROOT)
                .startsWith(vendor.toLowerCase(java.util.Locale.ROOT))
                ? modelName
                : (vendor + " " + modelName).trim();
        audit(context, "biometric.device.created", saved.getId(),
                "Registered biometric device " + serial + " (" + modelLabel + ").");
        return DeviceDto.from(saved, model);
    }

    @Override
    public DeviceDto patchDevice(BiometricActorContext context, String deviceId, DevicePatchRequest request) {
        String tenantId = requireTenantId(context);
        BiometricDevice device = requireDevice(tenantId, deviceId);
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Patch payload is required.");
        }
        if (request.label() != null) {
            device.setLabel(blankToNull(request.label()));
        }
        if (request.locationLabel() != null) {
            device.setLocationLabel(blankToNull(request.locationLabel()));
        }
        if (request.ipAddress() != null) {
            device.setIpAddress(blankToNull(request.ipAddress()));
        }
        if (request.port() != null) {
            device.setPort(request.port());
        }
        if (request.autoMapByEmployeeCode() != null) {
            device.setAutoMapByEmployeeCode(request.autoMapByEmployeeCode());
        }
        if (request.punchPolicy() != null) {
            device.setPunchPolicy(parsePolicy(request.punchPolicy()));
        }
        if (request.status() != null) {
            device.setStatus(parseStatus(request.status()));
        }
        if (request.connectorId() != null) {
            String connectorId = blankToNull(request.connectorId());
            if (connectorId != null) {
                requireConnector(tenantId, connectorId);
            }
            device.setConnectorId(connectorId);
            if (connectorId != null) {
                link(tenantId, connectorId, device.getId());
            }
        }
        device.setUpdatedAt(clock.instant());
        BiometricDevice saved = deviceRepository.save(device);
        audit(context, "biometric.device.updated", saved.getId(),
                "Updated biometric device " + saved.getSerialNumber() + ".");
        return DeviceDto.from(saved, modelRepository.findById(saved.getModelId()).orElse(null));
    }

    @Override
    public DeviceDto disableDevice(BiometricActorContext context, String deviceId) {
        String tenantId = requireTenantId(context);
        BiometricDevice device = requireDevice(tenantId, deviceId);
        device.setStatus(DeviceStatus.DISABLED);
        device.setUpdatedAt(clock.instant());
        BiometricDevice saved = deviceRepository.save(device);
        audit(context, "biometric.device.disabled", saved.getId(),
                "Disabled biometric device " + saved.getSerialNumber() + ".");
        return DeviceDto.from(saved, modelRepository.findById(saved.getModelId()).orElse(null));
    }

    @Override
    @Transactional(readOnly = true)
    public TestConnectionDto testConnection(BiometricActorContext context, String deviceId) {
        String tenantId = requireTenantId(context);
        BiometricDevice device = requireDevice(tenantId, deviceId);
        BiometricDeviceModel model = modelRepository.findById(device.getModelId()).orElse(null);
        String verification = model == null ? null : model.getVerificationStatus();
        String protocol = model == null ? null : model.getProtocol();
        if ("SIMULATOR_VERIFIED".equals(verification)) {
            return new TestConnectionDto(device.getId(), "REACHABLE", protocol, verification,
                    "Generic-push contract is reachable. This proves the Workzen platform path, "
                            + "not physical hardware compatibility.");
        }
        if ("PROTOCOL_DOCUMENTED".equals(verification)) {
            return new TestConnectionDto(device.getId(), "PROTOCOL_DOCUMENTED", protocol, verification,
                    "Official-protocol receiver is implemented and fixture-tested; hardware is NOT "
                            + "lab-verified. Point the device server URL at Workzen, then check the first "
                            + "live punch here (acceptance evidence). See "
                            + "docs/biometric/BIOMETRIC_VENDOR_COMPATIBILITY.md.");
        }
        return new TestConnectionDto(device.getId(), "PENDING_VERIFICATION", protocol, verification,
                "No lab-verified adapter exists for this vendor/model yet. Hardware verification is "
                        + "pending: register the device, then run the simulator/connector checks described in "
                        + "docs/biometric/BIOMETRIC_VENDOR_COMPATIBILITY.md. This is not reported as a success.");
    }

    // -- helpers ---------------------------------------------------------------

    private BiometricDevice requireDevice(String tenantId, String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "deviceId is required.");
        }
        return deviceRepository.findByIdAndTenantId(deviceId.trim(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Biometric device not found."));
    }

    private BiometricConnector requireConnector(String tenantId, String connectorId) {
        return connectorRepository.findByIdAndTenantId(connectorId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Connector not found in this workspace."));
    }

    private void link(String tenantId, String connectorId, String deviceId) {
        if (!connectorDeviceRepository.existsByTenantIdAndConnectorIdAndDeviceId(tenantId, connectorId, deviceId)) {
            var linkRow = new com.workzenhr.modules.attendance.biometric.domain.BiometricConnectorDevice(
                    tenantId, connectorId, deviceId);
            linkRow.setCreatedAt(clock.instant());
            connectorDeviceRepository.save(linkRow);
        }
    }

    private Map<String, BiometricDeviceModel> modelsById() {
        Map<String, BiometricDeviceModel> models = new java.util.HashMap<>();
        for (BiometricDeviceModel model : modelRepository.findAll()) {
            models.put(model.getId(), model);
        }
        return models;
    }

    private void audit(BiometricActorContext context, String action, String entityId, String summary) {
        tenantAuditPort.write(context.tenantId(), context.actorEmail(), context.actorRole(),
                action, "BIOMETRIC_DEVICE", entityId, summary, null);
    }

    private static PunchPolicy parsePolicy(String raw) {
        if (raw == null || raw.isBlank()) {
            return PunchPolicy.FIRST_IN_THEN_OUT;
        }
        try {
            return PunchPolicy.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "punchPolicy must be EXPLICIT_ONLY, FIRST_IN_THEN_OUT or ALTERNATING.");
        }
    }

    private static DeviceStatus parseStatus(String raw) {
        try {
            return DeviceStatus.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Invalid device status.");
        }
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
