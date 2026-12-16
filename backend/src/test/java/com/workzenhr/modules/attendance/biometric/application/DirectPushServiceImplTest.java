package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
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
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DirectPushServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String CONNECTOR = "conn-1";
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-09T04:00:00Z"), ZoneId.of("UTC"));

    @Mock private BiometricDeviceRepository deviceRepository;
    @Mock private BiometricConnectorRepository connectorRepository;
    @Mock private BiometricConnectorDeviceRepository linkRepository;
    @Mock private TenantProfilePort tenantProfilePort;

    private DirectPushServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DirectPushServiceImpl(
                deviceRepository, connectorRepository, linkRepository, tenantProfilePort, CLOCK);
    }

    private BiometricDevice device(String tenantId, String serial, String connectorId, DeviceStatus status) {
        BiometricDevice device = new BiometricDevice(tenantId, "bio-model-zkteco-adms", serial);
        device.setId("dev-" + tenantId);
        device.setConnectorId(connectorId);
        device.setStatus(status);
        return device;
    }

    @Test
    void resolveBySerialReturnsExistingConnectorBinding() {
        BiometricDevice device = device(TENANT, "SN1", CONNECTOR, DeviceStatus.REGISTERED);
        when(deviceRepository.findBySerialNumber("SN1")).thenReturn(List.of(device));

        Optional<DirectPushService.DirectPushBinding> binding = service.resolveBySerial("SN1");

        assertThat(binding).isPresent();
        assertThat(binding.get().machine().tenantId()).isEqualTo(TENANT);
        assertThat(binding.get().machine().connectorId()).isEqualTo(CONNECTOR);
        assertThat(binding.get().deviceId()).isEqualTo("dev-" + TENANT);
        verify(connectorRepository, never()).saveAndFlush(any());
    }

    @Test
    void resolveBySerialCreatesSystemConnectorAndLinksWhenUnbound() {
        BiometricDevice device = device(TENANT, "SN2", null, DeviceStatus.REGISTERED);
        when(deviceRepository.findBySerialNumber("SN2")).thenReturn(List.of(device));
        when(linkRepository.findByTenantIdAndDeviceId(TENANT, device.getId())).thenReturn(List.of());
        when(connectorRepository.findByTenantIdAndName(TENANT, "Direct push")).thenReturn(Optional.empty());
        when(connectorRepository.saveAndFlush(any(BiometricConnector.class))).thenAnswer(inv -> {
            BiometricConnector created = inv.getArgument(0);
            created.setId("sys-conn-1");
            return created;
        });
        when(linkRepository.existsByTenantIdAndConnectorIdAndDeviceId(TENANT, "sys-conn-1", device.getId()))
                .thenReturn(false);
        when(deviceRepository.save(any(BiometricDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        Optional<DirectPushService.DirectPushBinding> binding = service.resolveBySerial("SN2");

        assertThat(binding).isPresent();
        assertThat(binding.get().machine().connectorId()).isEqualTo("sys-conn-1");
        assertThat(device.getConnectorId()).isEqualTo("sys-conn-1");
        ArgumentCaptor<BiometricConnector> captor = ArgumentCaptor.forClass(BiometricConnector.class);
        verify(connectorRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Direct push");
        assertThat(captor.getValue().getVersion()).isEqualTo("direct-push");
        assertThat(captor.getValue().getApiTokenHash()).isNull();
        ArgumentCaptor<BiometricConnectorDevice> linkCaptor =
                ArgumentCaptor.forClass(BiometricConnectorDevice.class);
        verify(linkRepository).save(linkCaptor.capture());
        assertThat(linkCaptor.getValue().getConnectorId()).isEqualTo("sys-conn-1");
    }

    @Test
    void resolveBySerialRejectsUnknownDisabledAndAmbiguous() {
        when(deviceRepository.findBySerialNumber("UNKNOWN")).thenReturn(List.of());
        assertThat(service.resolveBySerial("UNKNOWN")).isEmpty();

        BiometricDevice disabled = device(TENANT, "SN-DIS", CONNECTOR, DeviceStatus.DISABLED);
        when(deviceRepository.findBySerialNumber("SN-DIS")).thenReturn(List.of(disabled));
        assertThat(service.resolveBySerial("SN-DIS")).isEmpty();

        BiometricDevice otherTenant = device("tenant-2", "SN-AMB", CONNECTOR, DeviceStatus.REGISTERED);
        BiometricDevice mine = device(TENANT, "SN-AMB", CONNECTOR, DeviceStatus.REGISTERED);
        when(deviceRepository.findBySerialNumber("SN-AMB")).thenReturn(List.of(mine, otherTenant));
        assertThat(service.resolveBySerial("SN-AMB")).isEmpty();

        assertThat(service.resolveBySerial("  ")).isEmpty();
    }

    @Test
    void ensurePrefixedBindingLinksUnboundSameTenantDevice() {
        BiometricDevice device = device(TENANT, "SN3", null, DeviceStatus.REGISTERED);
        var machine = MachineAuthContext.of(TENANT, CONNECTOR);
        when(deviceRepository.findByTenantIdAndSerialNumber(TENANT, "SN3")).thenReturn(Optional.of(device));
        when(linkRepository.findByTenantIdAndDeviceId(TENANT, device.getId())).thenReturn(List.of());
        when(linkRepository.existsByTenantIdAndConnectorIdAndDeviceId(TENANT, CONNECTOR, device.getId()))
                .thenReturn(false);
        when(deviceRepository.save(any(BiometricDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        DirectPushService.DirectPushBinding binding = service.ensurePrefixedBinding(machine, "SN3");

        assertThat(binding.deviceId()).isEqualTo(device.getId());
        assertThat(device.getConnectorId()).isEqualTo(CONNECTOR);
        verify(linkRepository).save(any(BiometricConnectorDevice.class));
    }

    @Test
    void ensurePrefixedBindingRejectsOtherConnectorDisabledAndForeignDevice() {
        var machine = MachineAuthContext.of(TENANT, CONNECTOR);

        when(deviceRepository.findByTenantIdAndSerialNumber(TENANT, "SN4"))
                .thenReturn(Optional.of(device(TENANT, "SN4", "other-conn", DeviceStatus.REGISTERED)));
        assertThatThrownBy(() -> service.ensurePrefixedBinding(machine, "SN4"))
                .isInstanceOf(BusinessException.class);

        when(deviceRepository.findByTenantIdAndSerialNumber(TENANT, "SN5"))
                .thenReturn(Optional.of(device(TENANT, "SN5", CONNECTOR, DeviceStatus.DISABLED)));
        assertThatThrownBy(() -> service.ensurePrefixedBinding(machine, "SN5"))
                .isInstanceOf(BusinessException.class);

        when(deviceRepository.findByTenantIdAndSerialNumber(TENANT, "SNX"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.ensurePrefixedBinding(machine, "SNX"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void zoneOfUsesTenantProfileTimezoneWithClockFallback() {
        when(tenantProfilePort.findById(TENANT)).thenReturn(Optional.of(
                new TenantProfile(TENANT, "T", null, null, null, "Asia/Kolkata", null, null, null)));
        assertThat(service.zoneOf(TENANT)).isEqualTo(ZoneId.of("Asia/Kolkata"));

        when(tenantProfilePort.findById("tenant-2")).thenReturn(Optional.empty());
        assertThat(service.zoneOf("tenant-2")).isEqualTo(ZoneId.of("UTC"));
    }

    @Test
    void touchBySerialUpdatesLastSeenAndConnectsRegisteredDevice() {
        BiometricDevice device = device(TENANT, "SN6", CONNECTOR, DeviceStatus.REGISTERED);
        var machine = MachineAuthContext.of(TENANT, CONNECTOR);
        when(deviceRepository.findByTenantIdAndSerialNumber(TENANT, "SN6"))
                .thenReturn(Optional.of(device));
        when(deviceRepository.save(any(BiometricDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        service.touchBySerial(machine, "SN6");

        assertThat(device.getLastSeenAt()).isEqualTo(CLOCK.instant());
        assertThat(device.getStatus()).isEqualTo(DeviceStatus.CONNECTED);
    }
}
