package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvResult;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.BiometricEmployeeMapping;
import com.workzenhr.modules.attendance.biometric.domain.MappingSource;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricEmployeeMappingRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeIdentificationPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BiometricMappingServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String DEVICE = "dev-1";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneOffset.UTC);
    private static final BiometricActorContext ACTOR = new BiometricActorContext(TENANT, "hr@example.com", "HR_ADMIN");

    @Mock private BiometricEmployeeMappingRepository mappingRepository;
    @Mock private BiometricDeviceRepository deviceRepository;
    @Mock private EmployeeIdentificationPort identificationPort;
    @Mock private EmployeeDirectoryPort directoryPort;
    @Mock private TenantAuditPort tenantAuditPort;

    private BiometricMappingServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BiometricMappingServiceImpl(
                mappingRepository, deviceRepository, identificationPort, directoryPort, tenantAuditPort, CLOCK);
        BiometricDevice device = new BiometricDevice(TENANT, "m1", "SN-1");
        device.setId(DEVICE);
        when(deviceRepository.findByIdAndTenantId(DEVICE, TENANT)).thenReturn(Optional.of(device));
    }

    private void stubEmployee(String employeeId, String name, String code) {
        when(directoryPort.summariesById(eq(TENANT), any()))
                .thenReturn(Map.of(employeeId, new EmployeeDirectoryPort.EmployeeSummary(employeeId, name, code)));
    }

    private BiometricEmployeeMapping current(String code, String employeeId) {
        BiometricEmployeeMapping row = new BiometricEmployeeMapping(TENANT, DEVICE, code, employeeId);
        row.setId("map-1");
        row.setSource(MappingSource.MANUAL);
        row.setValidFrom(CLOCK.instant());
        row.setCreatedAt(CLOCK.instant());
        row.setUpdatedAt(CLOCK.instant());
        return row;
    }

    @Test
    void upsertCreatesMappingWhenNoneExists() {
        stubEmployee("emp-1", "Asha Rao", "EMP001");
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "7"))
                .thenReturn(Optional.empty());
        when(mappingRepository.save(any(BiometricEmployeeMapping.class))).thenAnswer(inv -> {
            BiometricEmployeeMapping row = inv.getArgument(0);
            row.setId("map-new");
            return row;
        });

        MappingDto dto = service.upsertMapping(ACTOR, new MappingUpsertRequest(DEVICE, "7", "emp-1", null));

        assertThat(dto.employeeId()).isEqualTo("emp-1");
        assertThat(dto.employeeName()).isEqualTo("Asha Rao");
        assertThat(dto.employeeCode()).isEqualTo("EMP001");
        assertThat(dto.source()).isEqualTo("MANUAL");
        verify(tenantAuditPort).write(eq(TENANT), any(), any(), eq("biometric.mapping.upsert"), any(), any(), any(), any());
    }

    @Test
    void upsertReassignmentClosesPreviousRowPreservingHistory() {
        stubEmployee("emp-2", "Bala Dev", "EMP002");
        BiometricEmployeeMapping previous = current("7", "emp-1");
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "7"))
                .thenReturn(Optional.of(previous));
        when(mappingRepository.save(any(BiometricEmployeeMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        service.upsertMapping(ACTOR, new MappingUpsertRequest(DEVICE, "7", "emp-2", "transferred"));

        assertThat(previous.getValidTo()).isEqualTo(CLOCK.instant());
        ArgumentCaptor<BiometricEmployeeMapping> captor = ArgumentCaptor.forClass(BiometricEmployeeMapping.class);
        verify(mappingRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        BiometricEmployeeMapping created = captor.getAllValues().stream()
                .filter(row -> row.getValidTo() == null)
                .findFirst().orElseThrow();
        assertThat(created.getEmployeeId()).isEqualTo("emp-2");
    }

    @Test
    void upsertSameEmployeeIsIdempotentNoNewRow() {
        stubEmployee("emp-1", "Asha Rao", "EMP001");
        BiometricEmployeeMapping existing = current("7", "emp-1");
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "7"))
                .thenReturn(Optional.of(existing));

        MappingDto dto = service.upsertMapping(ACTOR, new MappingUpsertRequest(DEVICE, "7", "emp-1", null));

        assertThat(dto.employeeId()).isEqualTo("emp-1");
        verify(mappingRepository, never()).save(any());
    }

    @Test
    void upsertRejectsCrossTenantEmployee() {
        when(directoryPort.summariesById(eq(TENANT), any())).thenReturn(Map.of());

        assertThatThrownBy(() -> service.upsertMapping(ACTOR, new MappingUpsertRequest(DEVICE, "7", "foreign-emp", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Employee not found");
        verify(mappingRepository, never()).save(any());
    }

    @Test
    void csvImportAppliesValidRowsAndReportsProblemsPerRow() {
        stubEmployee("emp-1", "Asha Rao", "EMP001");
        when(identificationPort.findIdByTenantIdAndEmployeeCode(TENANT, "EMP001")).thenReturn(Optional.of("emp-1"));
        when(identificationPort.findIdByTenantIdAndEmployeeCode(TENANT, "NOPE")).thenReturn(Optional.empty());
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "7"))
                .thenReturn(Optional.empty());
        when(mappingRepository.save(any(BiometricEmployeeMapping.class))).thenAnswer(inv -> {
            BiometricEmployeeMapping row = inv.getArgument(0);
            row.setId("map-" + row.getDeviceEmployeeCode());
            return row;
        });

        MappingCsvResult result = service.importCsv(ACTOR, new MappingCsvRequest(DEVICE, List.of(
                new MappingCsvRequest.MappingCsvRow("7", "EMP001", null),
                new MappingCsvRequest.MappingCsvRow("7", "EMP001", null),
                new MappingCsvRequest.MappingCsvRow("8", "NOPE", null),
                new MappingCsvRequest.MappingCsvRow("", "EMP001", null))));

        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.errors()).hasSize(3);
        assertThat(result.errors()).anyMatch(e -> e.contains("duplicate"));
        assertThat(result.errors()).anyMatch(e -> e.contains("unknown employeeCode"));
        assertThat(result.errors()).anyMatch(e -> e.contains("blank"));
        assertThat(result.mappings()).hasSize(1);
    }

    @Test
    void removeMappingClosesCurrentRow() {
        BiometricEmployeeMapping existing = current("7", "emp-1");
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "7"))
                .thenReturn(Optional.of(existing));
        when(mappingRepository.save(any(BiometricEmployeeMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        service.removeMapping(ACTOR, DEVICE, "7");

        assertThat(existing.getValidTo()).isEqualTo(CLOCK.instant());
    }
}
