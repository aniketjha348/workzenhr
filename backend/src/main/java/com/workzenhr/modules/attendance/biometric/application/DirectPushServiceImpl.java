package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.attendance.application.AttendanceShiftCalculator;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnectorDevice;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.DeviceStatus;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Direct-push binding implementation (Wave BG). Root-mode
 * {@link #resolveBySerial} must run under the platform binding (no tenant
 * context bound yet) — the {@code VendorRootAuthFilter} saves/clears/restores
 * the tenant+session holders around the call, and
 * {@code TenantScopedTransactionManager.resolveBinding()} checks the machine
 * holder first for everything after authentication.
 */
@Service
@Transactional
public class DirectPushServiceImpl implements DirectPushService {

    private static final Logger LOG = LoggerFactory.getLogger(DirectPushServiceImpl.class);

    public static final String SYSTEM_CONNECTOR_NAME = "Direct push";
    public static final String SYSTEM_CONNECTOR_VERSION = "direct-push";
    private static final Duration TOUCH_THROTTLE = Duration.ofSeconds(60);

    private final BiometricDeviceRepository deviceRepository;
    private final BiometricConnectorRepository connectorRepository;
    private final BiometricConnectorDeviceRepository connectorDeviceRepository;
    private final TenantProfilePort tenantProfilePort;
    private final Clock clock;

    public DirectPushServiceImpl(
            BiometricDeviceRepository deviceRepository,
            BiometricConnectorRepository connectorRepository,
            BiometricConnectorDeviceRepository connectorDeviceRepository,
            TenantProfilePort tenantProfilePort,
            Clock clock) {
        this.deviceRepository = Objects.requireNonNull(deviceRepository);
        this.connectorRepository = Objects.requireNonNull(connectorRepository);
        this.connectorDeviceRepository = Objects.requireNonNull(connectorDeviceRepository);
        this.tenantProfilePort = Objects.requireNonNull(tenantProfilePort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public Optional<DirectPushBinding> resolveBySerial(String serialNumber) {
        if (serialNumber == null || serialNumber.isBlank()) {
            return Optional.empty();
        }
        List<BiometricDevice> enabled = deviceRepository.findBySerialNumber(serialNumber.trim()).stream()
                .filter(device -> device.getStatus() != DeviceStatus.DISABLED)
                .toList();
        if (enabled.size() != 1) {
            if (enabled.size() > 1) {
                // Serials are unique per tenant only: ambiguous = reject, never guess.
                LOG.warn("Direct-push serial {} is ambiguous across tenants ({} enabled devices); rejecting",
                        serialNumber.trim(), enabled.size());
            }
            return Optional.empty();
        }
        BiometricDevice device = enabled.get(0);
        String tenantId = device.getTenantId();
        String connectorId = resolveExistingConnectorId(tenantId, device);
        if (connectorId == null) {
            connectorId = systemConnector(tenantId).getId();
            link(tenantId, connectorId, device.getId());
            device.setConnectorId(connectorId);
            device.setUpdatedAt(clock.instant());
            deviceRepository.save(device);
        }
        return Optional.of(new DirectPushBinding(
                MachineAuthContext.of(tenantId, connectorId), device.getId()));
    }

    @Override
    public DirectPushBinding ensurePrefixedBinding(MachineAuthContext machine, String serialNumber) {
        MachineAuthContext auth = MachineAuthContext.require(machine);
        String tenantId = auth.tenantId();
        String connectorId = auth.connectorId();
        if (serialNumber == null || serialNumber.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Device serial is required.");
        }
        BiometricDevice device = deviceRepository.findByTenantIdAndSerialNumber(tenantId, serialNumber.trim())
                .orElseThrow(() -> new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "Device is not registered in this workspace."));
        if (device.getStatus() == DeviceStatus.DISABLED) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403, "Device is disabled.");
        }
        String boundConnector = resolveExistingConnectorId(tenantId, device);
        if (boundConnector != null && !boundConnector.equals(connectorId)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Device is bound to a different connector.");
        }
        if (boundConnector == null) {
            link(tenantId, connectorId, device.getId());
            device.setConnectorId(connectorId);
            device.setUpdatedAt(clock.instant());
            deviceRepository.save(device);
        }
        return new DirectPushBinding(auth, device.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public ZoneId zoneOf(String tenantId) {
        String timezone = tenantProfilePort.findById(tenantId)
                .map(TenantProfile::timezone)
                .orElse(null);
        return AttendanceShiftCalculator.resolveZone(timezone, clock);
    }

    @Override
    public void touchBySerial(MachineAuthContext machine, String serialNumber) {
        MachineAuthContext auth = MachineAuthContext.require(machine);
        if (serialNumber == null || serialNumber.isBlank()) {
            return;
        }
        Optional<BiometricDevice> found = deviceRepository
                .findByTenantIdAndSerialNumber(auth.tenantId(), serialNumber.trim());
        if (found.isEmpty()) {
            return;
        }
        BiometricDevice device = found.get();
        Instant now = clock.instant();
        if (device.getLastSeenAt() != null && device.getLastSeenAt().isAfter(now.minus(TOUCH_THROTTLE))) {
            return;
        }
        device.setLastSeenAt(now);
        if (device.getStatus() == DeviceStatus.REGISTERED
                || device.getStatus() == DeviceStatus.DISCONNECTED) {
            device.setStatus(DeviceStatus.CONNECTED);
        }
        device.setUpdatedAt(now);
        deviceRepository.save(device);
    }

    // -- helpers ---------------------------------------------------------------

    private String resolveExistingConnectorId(String tenantId, BiometricDevice device) {
        if (device.getConnectorId() != null && !device.getConnectorId().isBlank()) {
            return device.getConnectorId();
        }
        return connectorDeviceRepository.findByTenantIdAndDeviceId(tenantId, device.getId()).stream()
                .map(BiometricConnectorDevice::getConnectorId)
                .filter(id -> id != null && !id.isBlank())
                .findFirst()
                .orElse(null);
    }

    private BiometricConnector systemConnector(String tenantId) {
        Optional<BiometricConnector> existing = connectorRepository.findByTenantIdAndName(
                tenantId, SYSTEM_CONNECTOR_NAME);
        if (existing.isPresent()) {
            return existing.get();
        }
        BiometricConnector created = new BiometricConnector(tenantId, SYSTEM_CONNECTOR_NAME);
        created.setVersion(SYSTEM_CONNECTOR_VERSION);
        Instant now = clock.instant();
        created.setCreatedAt(now);
        created.setUpdatedAt(now);
        try {
            return connectorRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException race) {
            // Concurrent root-mode first contact created it: adopt the winner.
            return connectorRepository.findByTenantIdAndName(tenantId, SYSTEM_CONNECTOR_NAME)
                    .orElseThrow(() -> race);
        }
    }

    private void link(String tenantId, String connectorId, String deviceId) {
        if (!connectorDeviceRepository.existsByTenantIdAndConnectorIdAndDeviceId(tenantId, connectorId, deviceId)) {
            BiometricConnectorDevice linkRow = new BiometricConnectorDevice(tenantId, connectorId, deviceId);
            linkRow.setCreatedAt(clock.instant());
            connectorDeviceRepository.save(linkRow);
        }
    }
}
