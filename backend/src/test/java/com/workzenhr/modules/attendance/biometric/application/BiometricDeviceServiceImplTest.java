package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceCreateRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDeviceModel;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceModelRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BiometricDeviceServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneOffset.UTC);
    private static final BiometricActorContext ACTOR = new BiometricActorContext(TENANT, "hr@example.com", "HR_ADMIN");

    @Mock private BiometricDeviceRepository deviceRepository;
    @Mock private BiometricDeviceModelRepository modelRepository;
    @Mock private BiometricConnectorRepository connectorRepository;
    @Mock private BiometricConnectorDeviceRepository connectorDeviceRepository;
    @Mock private TenantAuditPort tenantAuditPort;

    private BiometricDeviceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BiometricDeviceServiceImpl(
                deviceRepository, modelRepository, connectorRepository, connectorDeviceRepository,
                tenantAuditPort, CLOCK);
    }

    private BiometricDeviceModel model(String verification) {
        return new BiometricDeviceModel("m1", "ZKTeco", "K40", "ADMS_PUSH", "FINGERPRINT", "fw-x", verification, "note");
    }

    @Test
    void createDevicePersistsTenantScopedRowAndAudits() {
        when(modelRepository.findById("m1")).thenReturn(Optional.of(model("PENDING")));
        when(deviceRepository.existsByTenantIdAndSerialNumber(TENANT, "SN-1")).thenReturn(false);
        when(deviceRepository.save(any(BiometricDevice.class))).thenAnswer(inv -> {
            BiometricDevice device = inv.getArgument(0);
            device.setId("dev-1");
            return device;
        });

        DeviceDto dto = service.createDevice(ACTOR,
                new DeviceCreateRequest("m1", "SN-1", "Gate", "HQ", null, null, null, null, null));

        assertThat(dto.id()).isEqualTo("dev-1");
        assertThat(dto.tenantId()).isEqualTo(TENANT);
        assertThat(dto.vendor()).isEqualTo("ZKTeco");
        assertThat(dto.status()).isEqualTo("REGISTERED");
        assertThat(dto.verificationStatus()).isEqualTo("PENDING");
        verify(tenantAuditPort).write(org.mockito.ArgumentMatchers.eq(TENANT),
                org.mockito.ArgumentMatchers.eq("hr@example.com"), any(), org.mockito.ArgumentMatchers.eq("biometric.device.created"),
                org.mockito.ArgumentMatchers.eq("BIOMETRIC_DEVICE"), org.mockito.ArgumentMatchers.eq("dev-1"),
                any(), any());
    }

    @Test
    void createDeviceRejectsDuplicateSerialAndUnknownModel() {
        when(modelRepository.findById("m1")).thenReturn(Optional.of(model("PENDING")));
        when(deviceRepository.existsByTenantIdAndSerialNumber(TENANT, "SN-1")).thenReturn(true);

        assertThatThrownBy(() -> service.createDevice(ACTOR,
                new DeviceCreateRequest("m1", "SN-1", null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("serial number");

        when(modelRepository.findById("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createDevice(ACTOR,
                new DeviceCreateRequest("nope", "SN-9", null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("model");
        verify(deviceRepository, never()).save(any());
    }

    @Test
    void createDeviceRejectsCrossTenantConnector() {
        when(modelRepository.findById("m1")).thenReturn(Optional.of(model("PENDING")));
        when(deviceRepository.existsByTenantIdAndSerialNumber(TENANT, "SN-1")).thenReturn(false);
        when(connectorRepository.findByIdAndTenantId("foreign", TENANT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createDevice(ACTOR,
                new DeviceCreateRequest("m1", "SN-1", null, null, null, null, "foreign", null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Connector");
        verify(deviceRepository, never()).save(any());
    }

    @Test
    void testConnectionIsHonestForPhysicalVendor() {
        BiometricDevice device = new BiometricDevice(TENANT, "m1", "SN-1");
        device.setId("dev-1");
        when(deviceRepository.findByIdAndTenantId("dev-1", TENANT)).thenReturn(Optional.of(device));
        when(modelRepository.findById("m1")).thenReturn(Optional.of(model("PENDING")));

        var result = service.testConnection(ACTOR, "dev-1");

        assertThat(result.status()).isEqualTo("PENDING_VERIFICATION");
        assertThat(result.message()).contains("not reported as a success");
    }

    @Test
    void testConnectionForGenericPushReportsContractOnly() {
        BiometricDevice device = new BiometricDevice(TENANT, "m1", "SN-1");
        device.setId("dev-1");
        when(deviceRepository.findByIdAndTenantId("dev-1", TENANT)).thenReturn(Optional.of(device));
        when(modelRepository.findById("m1")).thenReturn(Optional.of(model("SIMULATOR_VERIFIED")));

        var result = service.testConnection(ACTOR, "dev-1");

        assertThat(result.status()).isEqualTo("REACHABLE");
        assertThat(result.message()).contains("not physical hardware");
    }

    @Test
    void missingTenantContextFailsLoudly() {
        assertThatThrownBy(() -> service.listDevices(new BiometricActorContext(null, "a@b.c", "HR")))
                .isInstanceOf(BusinessException.class);
    }
}
