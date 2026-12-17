package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftType;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Employee own-schedule resolution (#66): assigned shifts, tenant default,
 * unassigned static fallback, weekly off, holidays, shift changes, overnight
 * shifts and window validation.
 */
@ExtendWith(MockitoExtension.class)
class MyScheduleServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    // 2026-12-17 04:00 UTC = 09:30 IST (Thursday)
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T04:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ShiftAssignmentResolver resolver;

    @Mock
    private HolidayRepository holidayRepository;

    @Mock
    private TenantProfilePort tenantProfilePort;

    private final Map<LocalDate, ShiftAssignmentResolver.Resolution> byDate = new HashMap<>();
    private MyScheduleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new MyScheduleServiceImpl(resolver, holidayRepository, tenantProfilePort, null, CLOCK);
        lenient().when(tenantProfilePort.findById(TENANT)).thenReturn(Optional.of(
                new TenantProfile(TENANT, "Acme", null, null, List.of(0), "Asia/Kolkata", null, null, null)));
        lenient().when(resolver.resolve(eq(TENANT), any(), any())).thenAnswer(inv -> {
            LocalDate date = inv.getArgument(2);
            return byDate.getOrDefault(date,
                    new ShiftAssignmentResolver.Resolution(null, ShiftAssignmentResolver.SOURCE_FALLBACK_SHIFT, null));
        });
        lenient().when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                eq(TENANT), any(), any())).thenReturn(List.of());
    }

    private static Shift shift(String id, String name, String start, String end) {
        Shift shift = new Shift(TENANT, name, start, end);
        shift.setId(id);
        shift.setBreakMinutes(60);
        shift.setShiftType(ShiftType.FIXED);
        return shift;
    }

    private void assign(LocalDate date, Shift shift, String source, String assignmentId) {
        byDate.put(date, new ShiftAssignmentResolver.Resolution(shift, source, assignmentId));
    }

    @Test
    void assignedShiftIsScheduledWithShiftDetailsInTenantTimezone() {
        LocalDate day = LocalDate.of(2026, 12, 17); // Thursday
        assign(day, shift("s1", "General", "09:00", "18:00"), ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT, "a1");

        MyScheduleResponse response = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(day, day));

        assertThat(response.timezone()).isEqualTo("Asia/Kolkata");
        assertThat(response.today()).isEqualTo(day);
        MyScheduleDayDTO dayDto = response.days().get(0);
        assertThat(dayDto.state()).isEqualTo("SHIFT");
        assertThat(dayDto.dayOfWeek()).isEqualTo("THURSDAY");
        assertThat(dayDto.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT);
        assertThat(dayDto.shift()).isNotNull();
        assertThat(dayDto.shift().name()).isEqualTo("General");
        assertThat(dayDto.shift().startTime()).isEqualTo("09:00");
        assertThat(dayDto.shift().endTime()).isEqualTo("18:00");
        assertThat(dayDto.shift().expectedMinutes()).isEqualTo(540);
        assertThat(dayDto.shift().overnight()).isFalse();
        assertThat(dayDto.shift().defaultShift()).isFalse();
    }

    @Test
    void staticFallbackIsReportedAsUnassignedNeverAsAShift() {
        LocalDate day = LocalDate.of(2026, 12, 17);

        MyScheduleDayDTO dayDto = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(day, day)).days().get(0);

        assertThat(dayDto.state()).isEqualTo("UNASSIGNED");
        assertThat(dayDto.shift()).isNull();
    }

    @Test
    void tenantDefaultShiftIsScheduledAndFlagged() {
        LocalDate day = LocalDate.of(2026, 12, 17);
        Shift def = shift("s0", "Default 10-19", "10:00", "19:00");
        def.setIsDefault(Boolean.TRUE);
        assign(day, def, ShiftAssignmentResolver.SOURCE_DEFAULT_SHIFT, null);

        MyScheduleDayDTO dayDto = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(day, day)).days().get(0);

        assertThat(dayDto.state()).isEqualTo("SHIFT");
        assertThat(dayDto.shift().defaultShift()).isTrue();
        assertThat(dayDto.source()).isEqualTo(ShiftAssignmentResolver.SOURCE_DEFAULT_SHIFT);
    }

    @Test
    void weeklyOffUsesShiftDaysThenTenantSetting() {
        LocalDate sunday = LocalDate.of(2026, 12, 20);
        Shift weekdayShift = shift("s1", "General", "09:00", "18:00");
        shiftWithWeeklyOff(weekdayShift, 0);
        assign(sunday, weekdayShift, ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT, "a1");

        MyScheduleDayDTO fromShift = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(sunday, sunday)).days().get(0);
        assertThat(fromShift.state()).isEqualTo("WEEKLY_OFF");
        assertThat(fromShift.shift()).isNull();

        // Unassigned Sunday: tenant weekly off (0=Sunday) still applies.
        byDate.clear();
        MyScheduleDayDTO fromTenant = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(sunday, sunday)).days().get(0);
        assertThat(fromTenant.state()).isEqualTo("WEEKLY_OFF");
    }

    @Test
    void holidayWinsOverWeeklyOffAndHasNoShift() {
        LocalDate sunday = LocalDate.of(2026, 12, 20);
        Holiday holiday = new Holiday();
        holiday.setName("Winter Holiday");
        holiday.setDate(sunday);
        when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                eq(TENANT), eq(sunday), eq(sunday))).thenReturn(List.of(holiday));
        assign(sunday, shift("s1", "General", "09:00", "18:00"), ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT, "a1");

        MyScheduleDayDTO dayDto = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(sunday, sunday)).days().get(0);

        assertThat(dayDto.state()).isEqualTo("HOLIDAY");
        assertThat(dayDto.holidayName()).isEqualTo("Winter Holiday");
        assertThat(dayDto.shift()).isNull();
    }

    @Test
    void shiftChangeIsFlaggedAgainstThePreviousWorkingShift() {
        LocalDate thursday = LocalDate.of(2026, 12, 17);
        LocalDate friday = LocalDate.of(2026, 12, 18);
        LocalDate saturday = LocalDate.of(2026, 12, 19);
        assign(thursday, shift("s1", "Day", "09:00", "18:00"), ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT, "a1");
        assign(friday, shift("s1", "Day", "09:00", "18:00"), ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT, "a1");
        assign(saturday, shift("s2", "Night", "22:00", "06:00"), ShiftAssignmentResolver.SOURCE_EMPLOYEE_ASSIGNMENT, "a2");
        byDate.get(saturday).shift().setShiftType(ShiftType.OVERNIGHT);

        List<MyScheduleDayDTO> days = service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(thursday, saturday)).days();

        assertThat(days.get(0).shiftChanged()).isFalse();
        assertThat(days.get(1).shiftChanged()).isFalse();
        assertThat(days.get(2).shiftChanged()).isTrue();
        assertThat(days.get(2).shift().overnight()).isTrue();
        assertThat(days.get(2).shift().expectedMinutes()).isEqualTo(480);
        assertThat(days.get(2).shift().shiftType()).isEqualTo("OVERNIGHT");
    }

    @Test
    void defaultWindowIsFourteenDaysFromTenantToday() {
        // 20:00 UTC on 16 Dec = 01:30 IST on 17 Dec -> tenant "today" is the 17th.
        Clock lateUtc = Clock.fixed(Instant.parse("2026-12-16T20:00:00Z"), ZoneOffset.UTC);
        MyScheduleServiceImpl lateService =
                new MyScheduleServiceImpl(resolver, holidayRepository, tenantProfilePort, null, lateUtc);

        MyScheduleResponse response = lateService.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(null, null));

        assertThat(response.today()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(response.days()).hasSize(14);
        assertThat(response.days().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(response.days().get(13).date()).isEqualTo(LocalDate.of(2026, 12, 30));
    }

    @Test
    void unlinkedEmployeeIsRejectedWithTheEssErrorCode() {
        assertThatThrownBy(() -> service.getMySchedule(
                new MyScheduleActorContext(TENANT, null), new MyScheduleQuery(null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).errorCode()).isEqualTo("NO_EMPLOYEE_PROFILE"));
    }

    @Test
    void invalidAndOversizedWindowsAreRejected() {
        LocalDate from = LocalDate.of(2026, 12, 17);
        assertThatThrownBy(() -> service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(from, from.minusDays(1))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("'from' must not be after 'to'");
        assertThatThrownBy(() -> service.getMySchedule(
                new MyScheduleActorContext(TENANT, EMPLOYEE), new MyScheduleQuery(from, from.plusDays(62))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot exceed");
    }

    private static void shiftWithWeeklyOff(Shift shift, Integer... days) {
        shift.setWeeklyOffDays(days);
    }
}
