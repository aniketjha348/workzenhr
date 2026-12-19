package com.workzenhr.modules.attendance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.platform.tenant.EmployeeRosterPort;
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
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Whole-org roster board (issue #109): one week/month grid of employees × days
 * with the effective shift resolved per day, plus holiday and weekly-off
 * overlays. Resolution is the same precedence as every other schedule surface
 * ({@link ShiftAssignmentResolver}: EMPLOYEE → DEPARTMENT → TEAM → LOCATION →
 * DESIGNATION → legacy shift → tenant default), batched per employee through
 * {@link ShiftAssignmentResolver#resolveRange} so a month costs the same
 * number of queries as a day.
 *
 * <p>Employee facts come from the optional {@link EmployeeRosterPort} (absent
 * port = empty board, never invented people). The roster is capped at 200 rows
 * like the shifts roster block; {@code total} keeps the full count. Group-tier
 * resolution uses the employee's department/location/designation ids supplied
 * by the roster; team memberships are still unmodelled and therefore skipped.
 */
@Service
@Transactional(readOnly = true)
public class ShiftRosterBoardServiceImpl implements ShiftRosterBoardService {

    static final String STATE_SHIFT = "SHIFT";
    static final String STATE_WEEKLY_OFF = "WEEKLY_OFF";
    static final String STATE_HOLIDAY = "HOLIDAY";
    static final String STATE_UNASSIGNED = "UNASSIGNED";

    private static final int DEFAULT_WINDOW_DAYS = 7;
    private static final int MAX_WINDOW_DAYS = 62;
    private static final int ROSTER_PAGE_SIZE = 200;

    private final ShiftAssignmentResolver resolver;
    private final HolidayRepository holidayRepository;
    private final Clock clock;
    private TenantProfilePort tenantProfilePort;
    private EmployeeRosterPort rosterPort;

    @Autowired
    public ShiftRosterBoardServiceImpl(ShiftAssignmentResolver resolver,
                                       HolidayRepository holidayRepository,
                                       Clock clock) {
        this.resolver = resolver;
        this.holidayRepository = holidayRepository;
        this.clock = clock;
    }

    @Autowired(required = false)
    public void setTenantProfilePort(TenantProfilePort tenantProfilePort) {
        this.tenantProfilePort = tenantProfilePort;
    }

    @Autowired(required = false)
    public void setRosterPort(EmployeeRosterPort rosterPort) {
        this.rosterPort = rosterPort;
    }

    @Override
    public ShiftRosterBoardResponse rosterBoard(ShiftActorContext context, LocalDate from, LocalDate to) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context == null ? null : context.tenantId());
        TenantProfile profile = tenantProfile(tenantId);
        ZoneId zone = AttendanceShiftCalculator.resolveZone(profile == null ? null : profile.timezone(), clock);
        LocalDate today = LocalDate.now(clock.withZone(zone));

        LocalDate windowFrom = from != null ? from : today;
        LocalDate windowTo = to != null ? to : windowFrom.plusDays(DEFAULT_WINDOW_DAYS - 1L);
        if (windowTo.isBefore(windowFrom)) {
            throw new BusinessException("'from' must not be after 'to'.");
        }
        if (windowFrom.plusDays(MAX_WINDOW_DAYS - 1L).isBefore(windowTo)) {
            throw new BusinessException("Roster range cannot exceed " + MAX_WINDOW_DAYS + " days.");
        }

        List<Integer> tenantWeeklyOff = profile == null || profile.weeklyOffDays() == null
                ? List.of() : profile.weeklyOffDays();
        Map<LocalDate, Holiday> holidays = holidaysByDate(tenantId, windowFrom, windowTo);

        List<ShiftRosterBoardDay> days = new ArrayList<>();
        for (LocalDate date = windowFrom; !date.isAfter(windowTo); date = date.plusDays(1)) {
            Holiday holiday = holidays.get(date);
            days.add(new ShiftRosterBoardDay(
                    date,
                    dayOfWeek(date),
                    holiday == null ? null : holiday.getName(),
                    holiday == null || holiday.getType() == null ? null : holiday.getType().name()));
        }

        List<EmployeeRosterPort.RosterMember> members =
                rosterPort == null ? List.of() : safeRoster(tenantId);
        List<ShiftRosterBoardEmployee> employees = new ArrayList<>();
        for (EmployeeRosterPort.RosterMember member : members) {
            if (member == null || member.employeeId() == null || employees.size() >= ROSTER_PAGE_SIZE) {
                continue;
            }
            EmployeeAssignmentContext assignment = new EmployeeAssignmentContext(
                    member.employeeId(),
                    member.departmentId(),
                    List.of(),
                    member.locationId(),
                    member.designationId(),
                    member.shiftId());
            Map<LocalDate, ShiftAssignmentResolver.Resolution> resolved =
                    resolver.resolveRange(tenantId, assignment, windowFrom, windowTo);
            List<ShiftRosterCellDTO> cells = new ArrayList<>(days.size());
            for (ShiftRosterBoardDay day : days) {
                cells.add(cell(day.date(), resolved.get(day.date()), holidays.get(day.date()), tenantWeeklyOff));
            }
            employees.add(new ShiftRosterBoardEmployee(
                    member.employeeId(),
                    member.name(),
                    member.employeeCode(),
                    member.departmentName(),
                    cells));
        }
        return new ShiftRosterBoardResponse(
                windowFrom, windowTo, zone.getId(), today, days, employees, members.size());
    }

    private ShiftRosterCellDTO cell(LocalDate date,
                                    ShiftAssignmentResolver.Resolution resolution,
                                    Holiday holiday,
                                    List<Integer> tenantWeeklyOff) {
        Shift shift = resolution == null ? null : resolution.shift();
        String source = resolution == null ? null : resolution.source();
        String assignmentId = resolution == null ? null : resolution.assignmentId();
        String holidayName = holiday == null ? null : holiday.getName();
        boolean assigned = shift != null && !ShiftAssignmentResolver.SOURCE_FALLBACK_SHIFT.equals(source);
        boolean weeklyOff = shift != null && weeklyOffDays(shift, tenantWeeklyOff).contains(dayIndex(date));

        String state;
        if (holidayName != null) {
            state = STATE_HOLIDAY;
        } else if (weeklyOff) {
            state = STATE_WEEKLY_OFF;
        } else if (assigned) {
            state = STATE_SHIFT;
        } else {
            state = STATE_UNASSIGNED;
        }
        boolean showShift = STATE_SHIFT.equals(state);
        return new ShiftRosterCellDTO(
                date,
                state,
                showShift ? shift.getId() : null,
                showShift ? shift.getName() : null,
                showShift ? shift.getStartTime() : null,
                showShift ? shift.getEndTime() : null,
                showShift && AttendanceShiftCalculator.isOvernightShift(shift),
                holidayName,
                source,
                assignmentId);
    }

    private List<EmployeeRosterPort.RosterMember> safeRoster(String tenantId) {
        try {
            List<EmployeeRosterPort.RosterMember> found = rosterPort.roster(tenantId);
            return found == null ? List.of() : found;
        } catch (RuntimeException ignored) {
            // Roster enrichment only: the board degrades to an empty grid.
            return List.of();
        }
    }

    private Map<LocalDate, Holiday> holidaysByDate(String tenantId, LocalDate from, LocalDate to) {
        Map<LocalDate, Holiday> result = new HashMap<>();
        if (holidayRepository == null) {
            return result;
        }
        List<Holiday> holidays = holidayRepository
                .findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(tenantId, from, to);
        if (holidays != null) {
            for (Holiday holiday : holidays) {
                if (holiday.getDate() != null) {
                    result.putIfAbsent(holiday.getDate(), holiday);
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

    private static List<Integer> weeklyOffDays(Shift shift, List<Integer> tenantWeeklyOff) {
        if (shift != null && shift.getWeeklyOffDays() != null && shift.getWeeklyOffDays().length > 0) {
            return Arrays.asList(shift.getWeeklyOffDays());
        }
        return tenantWeeklyOff == null ? List.of() : tenantWeeklyOff;
    }

    /** JS getDay() numbering: 0 = Sunday .. 6 = Saturday. */
    private static int dayIndex(LocalDate date) {
        return date.getDayOfWeek().getValue() % 7;
    }

    private static String dayOfWeek(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return Objects.requireNonNull(dow).name();
    }
}
