package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.IngestBatchResponseDto;
import com.workzenhr.modules.attendance.biometric.domain.BiometricAttendanceEvent;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.modules.attendance.biometric.domain.BiometricDevice;
import com.workzenhr.modules.attendance.biometric.domain.BiometricEmployeeMapping;
import com.workzenhr.modules.attendance.biometric.domain.DeviceStatus;
import com.workzenhr.modules.attendance.biometric.domain.EventStatus;
import com.workzenhr.modules.attendance.biometric.domain.PunchPolicy;
import com.workzenhr.modules.attendance.biometric.domain.VerificationMethod;
import com.workzenhr.modules.attendance.biometric.domain.BiometricRawEvent;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricAttendanceEventRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricConnectorRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricDeviceRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricEmployeeMappingRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricRawEventRepository;
import com.workzenhr.modules.attendance.biometric.infrastructure.BiometricSyncCheckpointRepository;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BiometricEventServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String CONNECTOR = "conn-1";
    private static final String DEVICE = "dev-1";
    private static final String EMPLOYEE = "emp-1";
    private static final Instant NOW = Instant.parse("2026-12-08T04:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final MachineAuthContext MACHINE = MachineAuthContext.of(TENANT, CONNECTOR);

    @Mock private BiometricDeviceRepository deviceRepository;
    @Mock private BiometricConnectorRepository connectorRepository;
    @Mock private BiometricConnectorDeviceRepository connectorDeviceRepository;
    @Mock private BiometricRawEventRepository rawEventRepository;
    @Mock private BiometricAttendanceEventRepository attendanceEventRepository;
    @Mock private BiometricEmployeeMappingRepository mappingRepository;
    @Mock private BiometricSyncCheckpointRepository checkpointRepository;
    @Mock private AttendanceRecordRepository attendanceRecordRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private EmployeeIdentificationPort identificationPort;
    @Mock private TenantProfilePort tenantProfilePort;

    private BiometricEventServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BiometricEventServiceImpl(
                deviceRepository, connectorRepository, connectorDeviceRepository, rawEventRepository,
                attendanceEventRepository, mappingRepository, checkpointRepository, attendanceRecordRepository,
                shiftRepository, identificationPort, tenantProfilePort, CLOCK);
        lenient().when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(eq(TENANT), eq(Boolean.TRUE)))
                .thenReturn(Optional.empty());
        lenient().when(tenantProfilePort.findById(TENANT))
                .thenReturn(Optional.of(new TenantProfile(TENANT, "Acme", null, null,
                        List.of(0, 6), "Asia/Kolkata", "CALENDAR", 1, false)));
        lenient().when(rawEventRepository.saveAndFlush(any(BiometricRawEvent.class))).thenAnswer(inv -> {
            BiometricRawEvent raw = inv.getArgument(0);
            raw.setId("raw-1");
            return raw;
        });
        lenient().when(attendanceEventRepository.save(any(BiometricAttendanceEvent.class))).thenAnswer(inv -> {
            BiometricAttendanceEvent event = inv.getArgument(0);
            if (event.getId() == null) {
                event.setId("evt-1");
            }
            return event;
        });
        lenient().when(checkpointRepository.findByTenantIdAndConnectorIdAndDeviceId(TENANT, CONNECTOR, DEVICE))
                .thenReturn(Optional.empty());
        BiometricConnector connector = new BiometricConnector(TENANT, "Gate-PC");
        connector.setId(CONNECTOR);
        lenient().when(connectorRepository.findById(CONNECTOR)).thenReturn(Optional.of(connector));
        lenient().when(connectorRepository.save(any(BiometricConnector.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private BiometricDevice device(PunchPolicy policy, boolean autoMap) {
        BiometricDevice device = new BiometricDevice(TENANT, "m1", "SN-1");
        device.setId(DEVICE);
        device.setStatus(DeviceStatus.CONNECTED);
        device.setConnectorId(CONNECTOR);
        device.setPunchPolicy(policy);
        device.setAutoMapByEmployeeCode(autoMap);
        return device;
    }

    private void stubBoundDevice(BiometricDevice device) {
        lenient().when(deviceRepository.findByIdAndTenantId(DEVICE, TENANT)).thenReturn(Optional.of(device));
    }

    private void stubNoDuplicates() {
        when(rawEventRepository.findByTenantIdAndDeviceIdAndExternalEventId(eq(TENANT), eq(DEVICE), anyString()))
                .thenReturn(Optional.empty());
        when(rawEventRepository.findByTenantIdAndDeviceIdAndPayloadHash(eq(TENANT), eq(DEVICE), anyString()))
                .thenReturn(Optional.empty());
    }

    private void stubMappedEmployee() {
        BiometricEmployeeMapping mapping = new BiometricEmployeeMapping(TENANT, DEVICE, "EMP001", EMPLOYEE);
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "EMP001"))
                .thenReturn(Optional.of(mapping));
    }

    private DeviceEventRequest event(String occurredAt, String type) {
        return new DeviceEventRequest(DEVICE, null, "EMP001", occurredAt, type, "FINGERPRINT", "ext-1");
    }

    @Test
    void explicitCheckInAppliesNewAttendanceRowWithBiometricSource() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, false));
        stubNoDuplicates();
        stubMappedEmployee();
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(TENANT, EMPLOYEE, LocalDate.of(2026, 12, 8)))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                eq(TENANT), eq(EMPLOYEE), any())).thenReturn(List.of());

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T09:15:00+05:30", "IN"))));

        assertThat(response.applied()).isEqualTo(1);
        assertThat(response.results().get(0).status()).isEqualTo("APPLIED");
        verify(attendanceRecordRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat((AttendanceRecord r) ->
                r.getTenantId().equals(TENANT)
                        && r.getEmployeeId().equals(EMPLOYEE)
                        && r.getDate().equals(LocalDate.of(2026, 12, 8))
                        && "BIOMETRIC".equals(r.getSource())
                        && r.getCheckIn().equals(LocalDateTime.of(2026, 12, 8, 9, 15))));
    }

    @Test
    void duplicateExternalEventIdReturnsDuplicateWithoutReapplying() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, false));
        BiometricRawEvent existingRaw = new BiometricRawEvent(TENANT, DEVICE, "EMP001", NOW, "hash-1");
        existingRaw.setId("raw-0");
        existingRaw.setNormalizedEventId("evt-0");
        BiometricAttendanceEvent existing = new BiometricAttendanceEvent(TENANT, "raw-0", DEVICE, "EMP001", NOW);
        existing.setId("evt-0");
        existing.setStatus(EventStatus.APPLIED);
        existing.setEmployeeId(EMPLOYEE);
        when(rawEventRepository.findByTenantIdAndDeviceIdAndExternalEventId(TENANT, DEVICE, "ext-1"))
                .thenReturn(Optional.of(existingRaw));
        when(attendanceEventRepository.findByIdAndTenantId("evt-0", TENANT)).thenReturn(Optional.of(existing));

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T09:15:00+05:30", "IN"))));

        assertThat(response.duplicates()).isEqualTo(1);
        assertThat(response.results().get(0).normalizedEventId()).isEqualTo("evt-0");
        verify(rawEventRepository, never()).saveAndFlush(any());
        verify(attendanceRecordRepository, never()).saveAndFlush(any());
    }

    @Test
    void unmappedEmployeeIsKeptAsUnmappedRow() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, false));
        stubNoDuplicates();
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "EMP001"))
                .thenReturn(Optional.empty());

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T09:15:00+05:30", "IN"))));

        assertThat(response.unmapped()).isEqualTo(1);
        assertThat(response.results().get(0).rejectReason()).isEqualTo("NO_EMPLOYEE_MAPPING");
        verify(attendanceRecordRepository, never()).saveAndFlush(any());
    }

    @Test
    void autoMapByEmployeeCodeResolvesWhenDeviceAllowsIt() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, true));
        stubNoDuplicates();
        when(mappingRepository.findByTenantIdAndDeviceIdAndDeviceEmployeeCodeAndValidToIsNull(TENANT, DEVICE, "EMP001"))
                .thenReturn(Optional.empty());
        when(identificationPort.findIdByTenantIdAndEmployeeCode(TENANT, "EMP001")).thenReturn(Optional.of(EMPLOYEE));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(TENANT, EMPLOYEE, LocalDate.of(2026, 12, 8)))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                eq(TENANT), eq(EMPLOYEE), any())).thenReturn(List.of());

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T09:15:00+05:30", "IN"))));

        assertThat(response.applied()).isEqualTo(1);
    }

    @Test
    void invalidTimestampBecomesFailedRowNotBatchFailure() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, false));
        when(rawEventRepository.findByTenantIdAndDeviceIdAndExternalEventId(eq(TENANT), eq(DEVICE), any()))
                .thenReturn(Optional.empty());
        when(rawEventRepository.findByTenantIdAndDeviceIdAndPayloadHash(eq(TENANT), eq(DEVICE), any()))
                .thenReturn(Optional.empty());

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("garbage", "IN"))));

        assertThat(response.failed()).isEqualTo(1);
        assertThat(response.results().get(0).rejectReason()).isEqualTo("INVALID_TIMESTAMP");
    }

    @Test
    void eventForForeignDeviceRejectsWholeBatch() {
        BiometricDevice foreign = new BiometricDevice("tenant-2", "m1", "SN-X");
        foreign.setId("dev-foreign");
        when(deviceRepository.findByIdAndTenantId("dev-foreign", TENANT)).thenReturn(Optional.empty());

        DeviceEventRequest foreignEvent = new DeviceEventRequest(
                "dev-foreign", null, "EMP001", "2026-12-08T09:15:00+05:30", "IN", "CARD", "ext-9");
        assertThatThrownBy(() -> service.ingestBatch(MACHINE, new IngestBatchRequest(List.of(foreignEvent))))
                .isInstanceOf(BusinessException.class);
        verify(rawEventRepository, never()).saveAndFlush(any());
    }

    @Test
    void unknownPunchWithExplicitOnlyPolicyConflicts() {
        stubBoundDevice(device(PunchPolicy.EXPLICIT_ONLY, false));
        stubNoDuplicates();
        stubMappedEmployee();

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T09:15:00+05:30", "UNKNOWN"))));

        assertThat(response.conflicts()).isEqualTo(1);
        assertThat(response.results().get(0).rejectReason()).isEqualTo("PUNCH_DIRECTION_UNKNOWN");
        verify(attendanceRecordRepository, never()).saveAndFlush(any());
    }

    @Test
    void unknownPunchWithFirstInPolicyBecomesCheckIn() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, false));
        stubNoDuplicates();
        stubMappedEmployee();
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(TENANT, EMPLOYEE, LocalDate.of(2026, 12, 8)))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                eq(TENANT), eq(EMPLOYEE), any())).thenReturn(List.of());

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T09:15:00+05:30", "UNKNOWN"))));

        assertThat(response.applied()).isEqualTo(1);
    }

    @Test
    void checkOutClaimsOpenSession() {
        stubBoundDevice(device(PunchPolicy.FIRST_IN_THEN_OUT, false));
        stubNoDuplicates();
        stubMappedEmployee();
        AttendanceRecord open = new AttendanceRecord(TENANT, EMPLOYEE, LocalDate.of(2026, 12, 8));
        open.setId("att-1");
        open.setStatus(AttendanceStatus.PRESENT);
        open.setCheckIn(LocalDateTime.of(2026, 12, 8, 9, 15));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(TENANT, EMPLOYEE, LocalDate.of(2026, 12, 8)))
                .thenReturn(Optional.of(open));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(open));
        when(attendanceRecordRepository.claimCheckOut(eq("att-1"), eq(TENANT), any(), any(), anyInt(), any()))
                .thenReturn(1);

        IngestBatchResponseDto response = service.ingestBatch(MACHINE,
                new IngestBatchRequest(List.of(event("2026-12-08T18:45:00+05:30", "OUT"))));

        assertThat(response.applied()).isEqualTo(1);
        verify(attendanceRecordRepository).claimCheckOut(eq("att-1"), eq(TENANT),
                eq(LocalDateTime.of(2026, 12, 8, 18, 45)), any(), anyInt(), any());
    }

    @Test
    void missingMachineContextFailsLoudly() {
        assertThatThrownBy(() -> service.ingestBatch(null, new IngestBatchRequest(List.of())))
                .isInstanceOf(BusinessException.class);
    }
}
