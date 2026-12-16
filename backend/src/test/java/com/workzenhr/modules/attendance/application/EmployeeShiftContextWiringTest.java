package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftSwapRequest;
import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftSwapRequestRepository;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort.EmployeeShiftContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

/**
 * W3 context construction at the other two resolver call sites: auto
 * check-out recompute and swap approval must hand the resolver the same
 * port-enriched context as punch (previously employee-only at all three).
 * The punch end-to-end DEPARTMENT proof lives in
 * {@link PunchShiftContextDepartmentTest}; here the captured context is the
 * assertion. Legacy constructions (no port) stay employee-only.
 */
@ExtendWith(MockitoExtension.class)
class EmployeeShiftContextWiringTest {

    private static final String TENANT = "tenant-1";

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    @Mock
    private ShiftSwapRequestRepository swapRepository;

    @Mock
    private ShiftAssignmentRepository assignmentRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private ShiftAssignmentResolver resolver;

    private static EmployeeShiftContext factsFor(String employeeId) {
        return new EmployeeShiftContext(
                employeeId, "dept-" + employeeId, List.of("team-1"),
                "loc-1", "des-1", "shift-legacy");
    }

    private static ObjectProvider<EmployeeShiftContextPort> providerFor(
            java.util.function.Function<String, EmployeeShiftContext> byEmployee) {
        EmployeeShiftContextPort port = (tenantId, employeeId) ->
                Optional.ofNullable(byEmployee.apply(employeeId));
        ObjectProvider<EmployeeShiftContextPort> provider = mock(ObjectProvider.class);
        lenient().when(provider.getIfAvailable()).thenReturn(port);
        return provider;
    }

    private static Shift fixedTimeShift() {
        Shift shift = new Shift(TENANT, "General", "09:00", "18:00");
        shift.setId("shift-1");
        shift.setBreakMinutes(60);
        shift.setGraceMinutes(15);
        shift.setOvertimeAfterMinutes(45);
        shift.setAutoCheckOutMode(AutoCheckOutMode.FIXED_TIME);
        shift.setAutoCheckOutValue("18:30");
        return shift;
    }

    private AttendanceRecord openRecord() {
        AttendanceRecord record = new AttendanceRecord(TENANT, "emp-1", LocalDate.of(2026, 6, 15));
        record.setId("rec-1");
        record.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 10));
        record.setSource("WEB");
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(record));
        when(attendanceRecordRepository.claimCheckOut(any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        when(resolver.resolveShift(any(), any(), any())).thenReturn(fixedTimeShift());
        return record;
    }

    @Test
    void autoCheckoutResolvesWithPortEnrichedContext() {
        openRecord();
        AutoCheckoutServiceImpl service = new AutoCheckoutServiceImpl(
                attendanceRecordRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-16T10:00:00Z"), ZoneId.of("UTC")),
                providerFor(EmployeeShiftContextWiringTest::factsFor));

        service.applyAutoCheckout(new ShiftActorContext(TENANT, "hr@example.com", "HR"), "rec-1");

        ArgumentCaptor<EmployeeAssignmentContext> captor = ArgumentCaptor.forClass(EmployeeAssignmentContext.class);
        verify(resolver).resolveShift(eq(TENANT), captor.capture(), eq(LocalDate.of(2026, 6, 15)));
        EmployeeAssignmentContext context = captor.getValue();
        assertThat(context.employeeId()).isEqualTo("emp-1");
        assertThat(context.departmentId()).isEqualTo("dept-emp-1");
        assertThat(context.teamIds()).containsExactly("team-1");
        assertThat(context.locationId()).isEqualTo("loc-1");
        assertThat(context.designationId()).isEqualTo("des-1");
        assertThat(context.legacyShiftId()).isEqualTo("shift-legacy");
    }

    @Test
    void autoCheckoutLegacyConstructionStaysEmployeeOnly() {
        openRecord();
        AutoCheckoutServiceImpl service = new AutoCheckoutServiceImpl(
                attendanceRecordRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-16T10:00:00Z"), ZoneId.of("UTC")));

        service.applyAutoCheckout(new ShiftActorContext(TENANT, "hr@example.com", "HR"), "rec-1");

        ArgumentCaptor<EmployeeAssignmentContext> captor = ArgumentCaptor.forClass(EmployeeAssignmentContext.class);
        verify(resolver).resolveShift(eq(TENANT), captor.capture(), any());
        EmployeeAssignmentContext context = captor.getValue();
        assertThat(context.employeeId()).isEqualTo("emp-1");
        assertThat(context.departmentId()).isNull();
        assertThat(context.teamIds()).isEmpty();
        assertThat(context.locationId()).isNull();
        assertThat(context.designationId()).isNull();
        assertThat(context.legacyShiftId()).isNull();
    }

    @Test
    void swapApprovalResolvesBothEmployeesWithPortEnrichedContexts() {
        ShiftSwapRequest swap = new ShiftSwapRequest(TENANT, "emp-1", LocalDate.of(2026, 6, 20));
        swap.setId("swap-1");
        swap.setTargetEmployeeId("emp-2");
        swap.setStatus(ShiftSwapStatus.PENDING);
        when(swapRepository.findByIdAndTenantId("swap-1", TENANT)).thenReturn(Optional.of(swap));
        lenient().when(swapRepository.claimDecide(
                        eq("swap-1"), eq(TENANT), eq(ShiftSwapStatus.PENDING), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    swap.setStatus(inv.getArgument(3));
                    return 1;
                });
        lenient().when(assignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(resolver.resolveShift(any(), any(), any())).thenAnswer(inv -> {
            EmployeeAssignmentContext context = inv.getArgument(1);
            Shift shift = new Shift(TENANT, "Shift " + context.employeeId(), "09:00", "18:00");
            shift.setId("shift-for-" + context.employeeId());
            return shift;
        });

        ShiftSwapServiceImpl service = new ShiftSwapServiceImpl(
                swapRepository, assignmentRepository, shiftRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")),
                providerFor(EmployeeShiftContextWiringTest::factsFor));

        service.decideSwap(
                new SwapActorContext(TENANT, "hr@example.com", "HR_MANAGER", "emp-9", List.of()),
                "swap-1", new ShiftSwapDecideRequest("approve", null));

        ArgumentCaptor<EmployeeAssignmentContext> captor = ArgumentCaptor.forClass(EmployeeAssignmentContext.class);
        verify(resolver, org.mockito.Mockito.times(2)).resolveShift(eq(TENANT), captor.capture(), any());
        List<EmployeeAssignmentContext> contexts = captor.getAllValues();
        assertThat(contexts).hasSize(2);
        assertThat(contexts.get(0).employeeId()).isEqualTo("emp-1");
        assertThat(contexts.get(0).departmentId()).isEqualTo("dept-emp-1");
        assertThat(contexts.get(0).legacyShiftId()).isEqualTo("shift-legacy");
        assertThat(contexts.get(1).employeeId()).isEqualTo("emp-2");
        assertThat(contexts.get(1).departmentId()).isEqualTo("dept-emp-2");
        assertThat(contexts.get(1).locationId()).isEqualTo("loc-1");
    }
}
