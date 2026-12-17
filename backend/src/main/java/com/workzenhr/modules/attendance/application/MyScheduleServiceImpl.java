package com.workzenhr.modules.attendance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employee own schedule (#66). Source of truth is {@link ShiftAssignmentResolver}
 * (EMPLOYEE &gt; DEPARTMENT &gt; TEAM &gt; LOCATION &gt; DESIGNATION &gt; legacy
 * shift &gt; tenant default). The static fallback shift is reported as
 * {@code UNASSIGNED}, never as a scheduled shift, so an employee with no
 * assignment never sees a made-up 09:00–18:00 day.
 *
 * <p>Day states: HOLIDAY (a tenant holiday on that date) &gt; WEEKLY_OFF (the
 * resolved shift's weekly-off days, else the tenant's weekly-off setting) &gt;
 * SHIFT (an assignment or the tenant's configured default shift) &gt;
 * UNASSIGNED. Dates are computed in the tenant timezone from
 * {@link TenantProfilePort}; overnight shifts keep their {@code HH:MM} pair
 * plus {@code overnight=true} and the rolled-over duration.
 */
@Service
@Transactional(readOnly = true)
public class MyScheduleServiceImpl implements MyScheduleService {

    static final String STATE_SHIFT = "SHIFT";
    static final String STATE_WEEKLY_OFF = "WEEKLY_OFF";
    static final String STATE_HOLIDAY = "HOLIDAY";
    static final String STATE_UNASSIGNED = "UNASSIGNED";

    private static final int DEFAULT_WINDOW_DAYS = 14;
    private static final int MAX_WINDOW_DAYS = 62;

    private final ShiftAssignmentResolver resolver;
    private final HolidayRepository holidayRepository;
    private final TenantProfilePort tenantProfilePort;
    private final ObjectProvider<EmployeeShiftContextPort> shiftContext;
    private final Clock clock;

    @Autowired
    public MyScheduleServiceImpl(ShiftAssignmentResolver resolver,
                                 HolidayRepository holidayRepository,
                                 TenantProfilePort tenantProfilePort,
                                 ObjectProvider<EmployeeShiftContextPort> shiftContext,
                                 Clock clock) {
        this.resolver = resolver;
        this.holidayRepository = holidayRepository;
        this.tenantProfilePort = tenantProfilePort;
        this.shiftContext = shiftContext;
        this.clock = clock;
    }

    /** Test/legacy construction without the employees org-context port or tenant profile. */
    public MyScheduleServiceImpl(ShiftAssignmentResolver resolver,
                                 HolidayRepository holidayRepository,
                                 Clock clock) {
        this(resolver, holidayRepository, null, null, clock);
    }

    @Override
    public MyScheduleResponse getMySchedule(MyScheduleActorContext context, MyScheduleQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context == null ? null : context.tenantId());
        String employeeId = context == null ? null : context.employeeId();
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("NO_EMPLOYEE_PROFILE", 400,
                    "Your account is not linked to an employee profile.");
        }

        TenantProfile profile = tenantProfile(tenantId);
        ZoneId zone = AttendanceShiftCalculator.resolveZone(profile == null ? null : profile.timezone(), clock);
        LocalDate today = LocalDate.now(clock.withZone(zone));

        LocalDate from = query == null || query.from() == null ? today : query.from();
        LocalDate to = query == null || query.to() == null ? from.plusDays(DEFAULT_WINDOW_DAYS - 1L) : query.to();
        if (to.isBefore(from)) {
            throw new BusinessException("'from' must not be after 'to'.");
        }
        if (from.plusDays(MAX_WINDOW_DAYS - 1L).isBefore(to)) {
            throw new BusinessException("Schedule range cannot exceed " + MAX_WINDOW_DAYS + " days.");
        }

        List<Integer> tenantWeeklyOff = tenantWeeklyOff(profile);
        Map<LocalDate, String> holidays = holidaysByDate(tenantId, from, to);
        EmployeeAssignmentContext assignment = assignmentContextFor(tenantId, employeeId);

        // Seed "previous working shift" from the day before the window so a
        // shift change on the first day is flagged too.
        DayResolution previous = resolveDay(tenantId, assignment, from.minusDays(1), holidays, tenantWeeklyOff);
        String previousShiftId = STATE_SHIFT.equals(previous.state) ? previous.shiftId : null;

        List<MyScheduleDayDTO> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DayResolution day = resolveDay(tenantId, assignment, date, holidays, tenantWeeklyOff);
            boolean changed = false;
            if (STATE_SHIFT.equals(day.state)) {
                changed = previousShiftId != null && !previousShiftId.equals(day.shiftId);
                previousShiftId = day.shiftId;
            }
            MyScheduleShiftDTO shiftDto = STATE_SHIFT.equals(day.state) ? toShiftDto(day.shift) : null;
            days.add(new MyScheduleDayDTO(
                    date,
                    dayOfWeek(date),
                    day.state,
                    shiftDto,
                    day.holidayName,
                    day.source,
                    changed));
        }
        return new MyScheduleResponse(zone.getId(), today, days);
    }

    private record DayResolution(String state, Shift shift, String shiftId, String holidayName, String source) {
    }

    private DayResolution resolveDay(String tenantId, EmployeeAssignmentContext assignment, LocalDate date,
                                     Map<LocalDate, String> holidays, List<Integer> tenantWeeklyOff) {
        ShiftAssignmentResolver.Resolution resolution = resolver.resolve(tenantId, assignment, date);
        Shift shift = resolution.shift();
        String source = resolution.source();
        String holidayName = holidays.get(date);
        boolean assigned = !ShiftAssignmentResolver.SOURCE_FALLBACK_SHIFT.equals(source) && shift != null;

        List<Integer> weeklyOff = weeklyOffDays(shift, tenantWeeklyOff);
        int dow = date.getDayOfWeek().getValue() % 7; // 0 = Sunday .. 6 = Saturday
        boolean isWeeklyOff = weeklyOff.contains(dow);

        String state;
        if (holidayName != null) {
            state = STATE_HOLIDAY;
        } else if (isWeeklyOff) {
            state = STATE_WEEKLY_OFF;
        } else if (assigned) {
            state = STATE_SHIFT;
        } else {
            state = STATE_UNASSIGNED;
        }
        return new DayResolution(state, shift, shift == null ? null : shift.getId(), holidayName, source);
    }

    private static List<Integer> weeklyOffDays(Shift shift, List<Integer> tenantWeeklyOff) {
        if (shift != null && shift.getWeeklyOffDays() != null && shift.getWeeklyOffDays().length > 0) {
            return Arrays.asList(shift.getWeeklyOffDays());
        }
        return tenantWeeklyOff;
    }

    private List<Integer> tenantWeeklyOff(TenantProfile profile) {
        if (profile == null || profile.weeklyOffDays() == null) {
            return List.of();
        }
        return profile.weeklyOffDays();
    }

    private Map<LocalDate, String> holidaysByDate(String tenantId, LocalDate from, LocalDate to) {
        Map<LocalDate, String> result = new HashMap<>();
        if (holidayRepository == null) {
            return result;
        }
        List<Holiday> holidays = holidayRepository
                .findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(tenantId, from, to);
        if (holidays != null) {
            for (Holiday holiday : holidays) {
                if (holiday.getDate() != null) {
                    result.putIfAbsent(holiday.getDate(), holiday.getName());
                }
            }
        }
        return result;
    }

    private TenantProfile tenantProfile(String tenantId) {
        if (tenantProfilePort == null) {
            return null;
        }
        try {
            return tenantProfilePort.findById(tenantId).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String dayOfWeek(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow.name();
    }

    private static MyScheduleShiftDTO toShiftDto(Shift shift) {
        boolean overnight = AttendanceShiftCalculator.isOvernightShift(shift);
        int expected = AttendanceShiftCalculator.shiftDurationMinutes(shift);
        return new MyScheduleShiftDTO(
                shift.getId(),
                shift.getName(),
                shift.getStartTime(),
                shift.getEndTime(),
                shift.getBreakMinutes() == null ? 0 : shift.getBreakMinutes(),
                expected,
                shift.getShiftType() == null ? null : shift.getShiftType().name(),
                overnight,
                Boolean.TRUE.equals(shift.getIsDefault()));
    }

    /**
     * Resolver context enriched with the employee's org dimensions via the
     * optional {@link EmployeeShiftContextPort}; employee-only when the port
     * is absent (same contract as the punch path).
     */
    private EmployeeAssignmentContext assignmentContextFor(String tenantId, String employeeId) {
        EmployeeShiftContextPort port = shiftContext == null ? null : shiftContext.getIfAvailable();
        if (port == null) {
            return EmployeeAssignmentContext.forEmployee(employeeId);
        }
        java.util.Optional<EmployeeShiftContextPort.EmployeeShiftContext> fetched = port.fetch(tenantId, employeeId);
        if (fetched == null || fetched.isEmpty()) {
            return EmployeeAssignmentContext.forEmployee(employeeId);
        }
        EmployeeShiftContextPort.EmployeeShiftContext facts = fetched.get();
        return new EmployeeAssignmentContext(
                employeeId,
                facts.departmentId(),
                facts.teamIds(),
                facts.locationId(),
                facts.designationId(),
                facts.legacyShiftId());
    }
}
