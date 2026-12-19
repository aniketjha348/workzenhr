package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.HolidayType;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.platform.tenant.EmployeeRosterPort;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Roster board: per-day states (holiday &gt; weekly off &gt; shift &gt;
 * unassigned), holiday overlay, roster cap semantics and window guard.
 */
@ExtendWith(MockitoExtension.class)
class ShiftRosterBoardServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Mock
    private ShiftAssignmentResolver resolver;

    @Mock
    private HolidayRepository holidayRepository;

    @Mock
    private TenantProfilePort tenantProfilePort;

    private ShiftRosterBoardServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ShiftRosterBoardServiceImpl(
                resolver, holidayRepository,
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneOffset.UTC));
        service.setTenantProfilePort(tenantProfilePort);
        lenient().when(tenantProfilePort.findById(TENANT)).thenReturn(Optional.of(
                new TenantProfile(TENANT, "Acme", null, null, List.of(0), "UTC", null, null, null)));
    }

    private static ShiftAssignmentResolver.Resolution shiftResolution(Shift shift, String source) {
        return new ShiftAssignmentResolver.Resolution(shift, source, null);
    }

    @Test
    void boardResolvesStatesAndHolidayOverlayPerEmployeeDay() {
        Shift dayShift = new Shift(TENANT, "General", "09:00", "18:00");
        dayShift.setId("shift-day");
        dayShift.setWeeklyOffDays(new Integer[] {2}); // Tuesday
        Shift fallback = AttendanceShiftCalculator.fallbackShift();

        service.setRosterPort(tenantId -> List.of(
                new EmployeeRosterPort.RosterMember(
                        "emp-1", "Asha Rao", "E-101", "Engineering", null, "dept-1", "loc-1", "des-1"),
                new EmployeeRosterPort.RosterMember(
                        "emp-2", "Vikram Shah", "E-102", null, null, null, null, null)));

        Holiday holiday = new Holiday(TENANT, "Founders Day", MONDAY.plusDays(2), HolidayType.COMPANY);
        when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                TENANT, MONDAY, MONDAY.plusDays(3))).thenReturn(List.of(holiday));

        when(resolver.resolveRange(eq(TENANT), any(), eq(MONDAY), eq(MONDAY.plusDays(3))))
                .thenAnswer(invocation -> {
                    EmployeeAssignmentContext ctx = invocation.getArgument(1);
                    Map<LocalDate, ShiftAssignmentResolver.Resolution> days = new LinkedHashMap<>();
                    for (LocalDate date = MONDAY; !date.isAfter(MONDAY.plusDays(3)); date = date.plusDays(1)) {
                        if ("emp-1".equals(ctx.employeeId()) && date.isBefore(MONDAY.plusDays(3))) {
                            days.put(date, shiftResolution(dayShift, ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT));
                        } else {
                            days.put(date, shiftResolution(fallback, ShiftAssignmentResolver.SOURCE_FALLBACK_SHIFT));
                        }
                    }
                    return days;
                });

        ShiftRosterBoardResponse board = service.rosterBoard(
                new ShiftActorContext(TENANT, "hr@example.com", "HR"), MONDAY, MONDAY.plusDays(3));

        assertThat(board.days()).hasSize(4);
        assertThat(board.days().get(2).holidayName()).isEqualTo("Founders Day");
        assertThat(board.days().get(2).holidayType()).isEqualTo("COMPANY");
        assertThat(board.employees()).hasSize(2);
        assertThat(board.total()).isEqualTo(2);

        List<ShiftRosterCellDTO> ashaDays = board.employees().get(0).days();
        assertThat(ashaDays).extracting(ShiftRosterCellDTO::state)
                .containsExactly("SHIFT", "WEEKLY_OFF", "HOLIDAY", "UNASSIGNED");
        assertThat(ashaDays.get(0).shiftName()).isEqualTo("General");
        assertThat(ashaDays.get(0).startTime()).isEqualTo("09:00");
        assertThat(ashaDays.get(1).shiftId()).isNull();
        assertThat(ashaDays.get(2).holidayName()).isEqualTo("Founders Day");
        assertThat(board.employees().get(1).days()).extracting(ShiftRosterCellDTO::state)
                .containsExactly("UNASSIGNED", "UNASSIGNED", "HOLIDAY", "UNASSIGNED");
    }

    @Test
    void boardWithoutRosterPortIsEmptyButKeepsDays() {
        ShiftRosterBoardResponse board = service.rosterBoard(
                new ShiftActorContext(TENANT, "hr@example.com", "HR"), MONDAY, MONDAY.plusDays(6));

        assertThat(board.days()).hasSize(7);
        assertThat(board.employees()).isEmpty();
        assertThat(board.total()).isZero();
    }

    @Test
    void boardRejectsWindowsLongerThan62DaysAndInvertedRanges() {
        ShiftActorContext ctx = new ShiftActorContext(TENANT, "hr@example.com", "HR");
        assertThatThrownBy(() -> service.rosterBoard(ctx, MONDAY, MONDAY.plusDays(62)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot exceed");
        assertThatThrownBy(() -> service.rosterBoard(ctx, MONDAY, MONDAY.minusDays(1)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not be after");
    }
}
