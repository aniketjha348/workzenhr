package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * DB adapter for {@link LeaveAttendanceMarkingPort}: marks an approved leave
 * request's working days {@link AttendanceStatus#ON_LEAVE} in the
 * attendance-owned {@code attendance_record} table.
 *
 * <p><b>Upsert rule (create-only, never overwrite):</b> for every day in
 * {@code [startDate, endDate]} that has no row yet under
 * {@code (tenant, employee, date)} a new row is created with
 * {@code status = ON_LEAVE}, {@code source = "LEAVE"}, zeroed counters and a
 * system note; a day that already has a row is skipped. The repo keeps no
 * documented overwrite rule, and the punch path treats ON_LEAVE as a
 * placeholder that a real punch replaces ({@code PunchServiceImpl} claims the
 * row and clears its system note). Overwriting an existing PRESENT/LATE row
 * (or clobbering a corrected row) would destroy a recorded attendance fact, so
 * the conservative rule is: only fill the days that would otherwise be
 * unmarked. Marking is idempotent — a second approval of the same range sees
 * its own rows and does nothing.
 *
 * <p><b>Working days:</b> the leave module counts days excluding the tenant's
 * weekly-off list, which comes from the caller's tenant actor context and is
 * not part of the port payload. The tenant weekly-off policy is not reachable
 * from this module (tenantworkspace-owned), so the adapter excludes the
 * default weekly-off only — Sunday (0 in the {@code 0=Sun..6=Sat} convention,
 * the same default the leave module applies when the list is absent) — and
 * never invents holiday logic. If the tenant configures extra weekly-offs, those
 * extra days get an ON_LEAVE row only where necessary; they are still skipped
 * when a record already exists.
 *
 * <p>Dates are validated ISO strings from the leave module; an unparseable or
 * reversed range is a silent no-op (the leave decision is already persisted and
 * must not fail here).
 */
@Component
@Transactional
public class LeaveAttendanceMarkingAdapter implements LeaveAttendanceMarkingPort {

    private static final String SOURCE = "LEAVE";
    private static final String NOTE = "On approved leave";
    /** 0=Sun..6=Sat default weekly-off, as in the leave module's normalizeWeeklyOffDays. */
    private static final DayOfWeek DEFAULT_WEEKLY_OFF = DayOfWeek.SUNDAY;

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final Clock clock;

    public LeaveAttendanceMarkingAdapter(AttendanceRecordRepository attendanceRecordRepository, Clock clock) {
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.clock = clock;
    }

    @Override
    public void markApprovedLeave(LeaveAttendanceNotice notice) {
        if (notice == null || isBlank(notice.tenantId()) || isBlank(notice.employeeId())) {
            return;
        }
        LocalDate start = parseOrNull(notice.startDate());
        LocalDate end = parseOrNull(notice.endDate());
        if (start == null || end == null || start.isAfter(end)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);

        // Fetch the range once and treat those days as taken: a day whose row
        // exists (any status) is never touched.
        Set<LocalDate> existing = new HashSet<>();
        List<AttendanceRecord> rows = attendanceRecordRepository
                .findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                        notice.tenantId(), notice.employeeId(), start, end);
        if (rows != null) {
            for (AttendanceRecord row : rows) {
                if (row != null && row.getDate() != null) {
                    existing.add(row.getDate());
                }
            }
        }

        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (DEFAULT_WEEKLY_OFF.equals(date.getDayOfWeek()) || existing.contains(date)) {
                continue;
            }
            AttendanceRecord record = new AttendanceRecord(notice.tenantId(), notice.employeeId(), date);
            record.setStatus(AttendanceStatus.ON_LEAVE);
            record.setSource(SOURCE);
            record.setNote(NOTE);
            record.setBreakMinutes(0);
            record.setLateMinutes(0);
            record.setOvertimeMinutes(0);
            record.setCreatedAt(now);
            record.setUpdatedAt(now);
            attendanceRecordRepository.save(record);
        }
    }

    private static LocalDate parseOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
