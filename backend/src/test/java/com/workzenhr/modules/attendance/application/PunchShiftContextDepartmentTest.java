package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort.EmployeeShiftContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

/**
 * W3 punch-path wiring: with the {@link EmployeeShiftContextPort} wired, a
 * DEPARTMENT assignment now applies on punch (the real
 * {@link ShiftAssignmentResolver} runs end to end here). Before this wiring
 * the punch path supplied an employee-only context, so only EMPLOYEE rows,
 * the tenant default, and the static fallback could ever hit. Port
 * absent/empty and the legacy constructions keep that employee-only
 * behaviour exactly.
 *
 * <p>Fixture: default shift 09:00–18:00 vs department shift 10:00–19:00. A
 * 09:30 IST punch is LATE 15 under the default but PRESENT under the
 * department shift, so the outcome itself proves which tier resolved.
 */
@ExtendWith(MockitoExtension.class)
class PunchShiftContextDepartmentTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    private static final String DEPARTMENT = "dept-1";
    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private ShiftAssignmentRepository assignmentRepository;

    private ShiftAssignmentResolver resolver;
    private Shift defaultShift;
    private Shift departmentShift;

    @BeforeEach
    void setUp() {
        resolver = new ShiftAssignmentResolver(assignmentRepository, shiftRepository);
        defaultShift = shift("shift-default", "09:00", "18:00", true);
        departmentShift = shift("shift-dept", "10:00", "19:00", false);

        lenient().when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(TENANT, Boolean.TRUE))
                .thenReturn(Optional.of(defaultShift));
        lenient().when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(any(), any()))
                .thenAnswer(inv -> {
                    String id = inv.getArgument(0);
                    if ("shift-default".equals(id)) {
                        return Optional.of(defaultShift);
                    }
                    if ("shift-dept".equals(id)) {
                        return Optional.of(departmentShift);
                    }
                    return Optional.empty();
                });
        lenient().when(assignmentRepository
                        .findByTenantIdAndSourceTypeAndSourceIdInOrderByEffectiveFromDescCreatedAtDesc(
                                any(), any(), any()))
                .thenAnswer(inv -> {
                    ShiftAssignmentSourceType type = inv.getArgument(1);
                    Collection<String> ids = inv.getArgument(2);
                    if (type == ShiftAssignmentSourceType.DEPARTMENT && ids.contains(DEPARTMENT)) {
                        ShiftAssignment row = new ShiftAssignment(
                                TENANT, ShiftAssignmentSourceType.DEPARTMENT, DEPARTMENT,
                                "shift-dept", LocalDate.of(2026, 1, 1));
                        row.setId("a-dept");
                        row.setCreatedAt(LocalDateTime.of(2026, 1, 1, 9, 0));
                        return List.of(row);
                    }
                    return List.of();
                });
        lenient().when(attendanceRecordRepository
                        .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                                any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(attendanceRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Shift shift(String id, String start, String end, boolean isDefault) {
        Shift shift = new Shift(TENANT, "Shift " + id, start, end);
        shift.setId(id);
        shift.setBreakMinutes(60);
        shift.setGraceMinutes(15);
        shift.setOvertimeAfterMinutes(45);
        shift.setIsDefault(isDefault);
        return shift;
    }

    private PunchActorContext ctx() {
        return new PunchActorContext(TENANT, EMPLOYEE, "Asia/Kolkata");
    }

    private Clock clockAt(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneId.of("UTC"));
    }

    private ObjectProvider<EmployeeShiftContextPort> providerReturning(Optional<EmployeeShiftContext> facts) {
        EmployeeShiftContextPort port = (tenantId, employeeId) -> facts;
        ObjectProvider<EmployeeShiftContextPort> provider = mock(ObjectProvider.class);
        lenient().when(provider.getIfAvailable()).thenReturn(port);
        return provider;
    }

    private ObjectProvider<EmployeeShiftContextPort> absentProvider() {
        ObjectProvider<EmployeeShiftContextPort> provider = mock(ObjectProvider.class);
        lenient().when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }

    private PunchServiceImpl wiredService(ObjectProvider<EmployeeShiftContextPort> provider) {
        // 04:00Z = 09:30 IST on 2026-06-15.
        return new PunchServiceImpl(
                attendanceRecordRepository, shiftRepository,
                clockAt("2026-06-15T04:00:00Z"), resolver, provider);
    }

    private void stubNoExistingRecord() {
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(TENANT, EMPLOYEE, DATE))
                .thenReturn(Optional.empty());
    }

    @Test
    void departmentAssignmentAppliesOnCheckInWhenPortIsWired() {
        stubNoExistingRecord();
        EmployeeShiftContext facts = new EmployeeShiftContext(
                EMPLOYEE, DEPARTMENT, List.of(), null, null, null);

        AttendanceRecordDTO dto = wiredService(providerReturning(Optional.of(facts))).checkIn(ctx());

        // 09:30 is before the 10:00 department start: PRESENT proves the
        // 09:00 default shift (which would make this LATE 15) did not resolve.
        assertThat(dto.status()).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(dto.lateMinutes()).isZero();
        assertThat(dto.date()).isEqualTo(DATE);
    }

    @Test
    void departmentAssignmentAppliesOnCheckOutWhenPortIsWired() {
        // Open record checked in 10:30 IST; check-out 19:30 IST (14:00Z).
        // Department shift 10:00-19:00: raw 540, worked 480, over 0.
        // Default shift 09:00-18:00 would give worked 570 / overtime 90.
        AttendanceRecord open = new AttendanceRecord(TENANT, EMPLOYEE, DATE);
        open.setId("rec-1");
        open.setCheckIn(LocalDateTime.of(2026, 6, 15, 10, 30));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
                        eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(open));
        when(attendanceRecordRepository.claimCheckOut(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any()))
                .thenReturn(1);
        AttendanceRecord updated = new AttendanceRecord(TENANT, EMPLOYEE, DATE);
        updated.setId("rec-1");
        updated.setCheckIn(LocalDateTime.of(2026, 6, 15, 10, 30));
        updated.setCheckOut(LocalDateTime.of(2026, 6, 15, 19, 30));
        updated.setWorkedMinutes(480);
        updated.setOvertimeMinutes(0);
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(updated));

        EmployeeShiftContext facts = new EmployeeShiftContext(
                EMPLOYEE, DEPARTMENT, List.of(), null, null, null);
        PunchServiceImpl service = new PunchServiceImpl(
                attendanceRecordRepository, shiftRepository,
                clockAt("2026-06-15T14:00:00Z"), resolver, providerReturning(Optional.of(facts)));

        AttendanceRecordDTO dto = service.checkOut(ctx());

        ArgumentCaptor<Integer> worked = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> overtime = ArgumentCaptor.forClass(Integer.class);
        org.mockito.Mockito.verify(attendanceRecordRepository).claimCheckOut(
                eq("rec-1"), eq(TENANT), any(), worked.capture(), overtime.capture(), any());
        assertThat(worked.getValue()).isEqualTo(480);
        assertThat(overtime.getValue()).isZero();
        assertThat(dto.workedMinutes()).isEqualTo(480);
    }

    @Test
    void emptyPortResultFallsBackToDefaultShiftOnCheckIn() {
        stubNoExistingRecord();

        AttendanceRecordDTO dto = wiredService(providerReturning(Optional.empty())).checkIn(ctx());

        // Employee-only context: the department tier is skipped, the 09:00
        // default applies and 09:30 is LATE 15.
        assertThat(dto.status()).isEqualTo(AttendanceStatus.LATE);
        assertThat(dto.lateMinutes()).isEqualTo(15);
    }

    @Test
    void absentPortFallsBackToDefaultShiftOnCheckIn() {
        stubNoExistingRecord();

        AttendanceRecordDTO dto = wiredService(absentProvider()).checkIn(ctx());

        assertThat(dto.status()).isEqualTo(AttendanceStatus.LATE);
        assertThat(dto.lateMinutes()).isEqualTo(15);
    }

    @Test
    void legacyFourArgConstructionKeepsEmployeeOnlyBehaviour() {
        stubNoExistingRecord();
        // Pre-wiring construction (resolver present, no shift-context port):
        // byte-identical employee-only resolution, department tier unreachable.
        PunchServiceImpl legacy = new PunchServiceImpl(
                attendanceRecordRepository, shiftRepository,
                clockAt("2026-06-15T04:00:00Z"), resolver);

        AttendanceRecordDTO dto = legacy.checkIn(ctx());

        assertThat(dto.status()).isEqualTo(AttendanceStatus.LATE);
        assertThat(dto.lateMinutes()).isEqualTo(15);
    }
}
