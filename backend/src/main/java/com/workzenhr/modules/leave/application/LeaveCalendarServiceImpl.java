package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link LeaveCalendarService} — port of TS
 * {@code services/leave-calendar.service.server.ts}.
 *
 * <p>Rules mirrored: tenant ONLY from the actor context; default month = the
 * current month in the tenant timezone; one entry per calendar day of the
 * month; APPROVED leave overlapping the month is clipped to the month window
 * (repository range query {@code findApprovedInRange} with the first/last day
 * of the month, then per-day expansion inside the month only).
 *
 * <p>Authorization (audit H5): the calendar shows colleagues' approved leave
 * dates, so it requires {@code leave:read_all} — plain employees must not
 * enumerate their team's absences. Enforced here (not only in the controller)
 * so any future caller inherits the gate. This is deliberately stricter than
 * the controller Javadoc claimed before the fix, which described a gate that
 * did not exist.
 *
 * <p>Deferred (cross-module, not faked): per-day holidays belong to the
 * attendance module and employee display names to the employees module —
 * neither is importable from {@code leave}. Holiday lists therefore stay empty
 * and {@code CalendarLeaveDTO.employeeName} is {@code null} until those ports
 * land; leave type name/colour come from the leave module's own relation.
 */
@Service
public class LeaveCalendarServiceImpl implements LeaveCalendarService {

    private final LeaveRequestRepository leaveRequestRepository;

    /** Optional employees-module profile facts: enriches CalendarLeaveDTO.employeeName. */
    private com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    /** Optional attendance-owned holiday names (SQL projection reader): fills CalendarDayDTO.holidays. */
    private LeaveHolidayDatesReader holidayDatesReader;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHolidayDatesReader(LeaveHolidayDatesReader holidayDatesReader) {
        this.holidayDatesReader = holidayDatesReader;
    }

    public LeaveCalendarServiceImpl(LeaveRequestRepository leaveRequestRepository) {
        this.leaveRequestRepository = leaveRequestRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public LeaveCalendarResponse getLeaveCalendar(LeaveActorContext ctx, LeaveCalendarQuery query) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        requireReadAll(ctx);
        String month = query != null && query.month() != null && !query.month().isBlank()
                ? query.month()
                : YearMonth.from(LeaveBalanceServiceImpl.todayInZone(ctx.timezone())).toString();
        YearMonth yearMonth;
        try {
            if (!month.matches("\\d{4}-(0[1-9]|1[0-2])")) {
                throw new BusinessException("Expected month in YYYY-MM format.");
            }
            yearMonth = YearMonth.parse(month);
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException("Expected month in YYYY-MM format.");
        }

        LocalDate first = yearMonth.atDay(1);
        LocalDate last = yearMonth.atEndOfMonth();

        Map<String, List<CalendarLeaveDTO>> leavesByDate = new LinkedHashMap<>();
        List<String> dates = new ArrayList<>();
        for (LocalDate d = first; !d.isAfter(last); d = d.plusDays(1)) {
            dates.add(d.toString());
            leavesByDate.put(d.toString(), new ArrayList<>());
        }

        List<LeaveRequest> approved = leaveRequestRepository.findApprovedInRange(
                tenantId, "APPROVED", first.toString(), last.toString());
        java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profiles =
                java.util.Map.of();
        if (employeeProfilePort != null && approved != null && !approved.isEmpty()) {
            java.util.List<String> ids = new java.util.ArrayList<>();
            for (LeaveRequest r : approved) {
                if (r != null && r.getEmployeeId() != null) {
                    ids.add(r.getEmployeeId());
                }
            }
            if (!ids.isEmpty()) {
                try {
                    java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> found =
                            employeeProfilePort.profilesById(tenantId, ids);
                    if (found != null) {
                        profiles = found;
                    }
                } catch (RuntimeException ignored) {
                    // Enrichment only: a failed lookup leaves employeeName null.
                }
            }
        }
        if (approved != null) {
            for (LeaveRequest request : approved) {
                if (request == null) {
                    continue;
                }
                LocalDate reqStart = LeaveAccrualServiceImpl.parseOrNull(request.getStartDate());
                LocalDate reqEnd = LeaveAccrualServiceImpl.parseOrNull(request.getEndDate());
                if (reqStart == null || reqEnd == null) {
                    continue;
                }
                LocalDate clippedStart = reqStart.isBefore(first) ? first : reqStart;
                LocalDate clippedEnd = reqEnd.isAfter(last) ? last : reqEnd;
                LeaveType type = request.getLeaveType();
                com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile =
                        request.getEmployeeId() == null ? null : profiles.get(request.getEmployeeId());
                CalendarLeaveDTO entry = new CalendarLeaveDTO(
                        profile == null || profile.displayName() == null || profile.displayName().isBlank()
                                ? null : profile.displayName(),
                        type == null ? null : type.getName(),
                        type == null ? null : type.getColorKey());
                for (LocalDate d = clippedStart; !d.isAfter(clippedEnd); d = d.plusDays(1)) {
                    List<CalendarLeaveDTO> dayLeaves = leavesByDate.get(d.toString());
                    if (dayLeaves != null) {
                        dayLeaves.add(entry);
                    }
                }
            }
        }

        // Holidays from the attendance-owned holiday table (tenant-scoped SQL
        // projection reader); empty when the reader is not wired.
        Map<String, String> holidayNames = Map.of();
        if (holidayDatesReader != null) {
            try {
                Map<String, String> found =
                        holidayDatesReader.holidayNames(tenantId, first.toString(), last.toString());
                if (found != null) {
                    holidayNames = found;
                }
            } catch (RuntimeException ignored) {
                // Holiday enrichment only: a failing read must not break the calendar.
            }
        }
        List<CalendarDayDTO> days = new ArrayList<>();
        for (String date : dates) {
            String holidayName = holidayNames.get(date);
            List<CalendarHolidayDTO> holidays = holidayName == null || holidayName.isBlank()
                    ? List.of() : List.of(new CalendarHolidayDTO(holidayName));
            days.add(new CalendarDayDTO(date, holidays, leavesByDate.getOrDefault(date, List.of())));
        }
        return new LeaveCalendarResponse(month, days);
    }

    /** {@code leave:read_all} (or OWNER's {@code "*"}) — see class docs. */
    private static void requireReadAll(LeaveActorContext ctx) {
        if (!LeaveBalanceServiceImpl.hasPermission(ctx, "leave:read_all")) {
            throw new BusinessException(
                    com.workzenhr.common.ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to view the leave calendar.");
        }
    }
}
