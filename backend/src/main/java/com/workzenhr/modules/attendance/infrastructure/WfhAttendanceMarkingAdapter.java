package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.platform.tenant.WfhAttendanceMarkingPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * DB adapter for {@link WfhAttendanceMarkingPort}: marks approved WFH working
 * days {@link AttendanceStatus#WFH} in the attendance-owned
 * {@code attendance_record} table.
 *
 * <p><b>Upsert rule (create-only, never overwrite):</b> for each requested date
 * with no row under {@code (tenant, employee, date)} a new row is created with
 * {@code status = WFH}, {@code source = "WFH"}, zeroed counters and a system
 * note; a day that already has a row is skipped. The punch path treats WFH as
 * a placeholder a real punch replaces, so overwriting an existing punch or a
 * corrected row would destroy a recorded fact. Marking is idempotent: a second
 * approval of the same range sees its own rows and does nothing.
 *
 * <p>WFH counts as present in attendance summaries and contributes zero LOP
 * (the payroll feed counts only ABSENT/HALF_DAY). Invalid dates are filtered;
 * an empty result is a silent no-op because the WFH decision is already
 * persisted and must not fail here.
 */
@Component
@Transactional
public class WfhAttendanceMarkingAdapter implements WfhAttendanceMarkingPort {

    private static final String SOURCE = "WFH";
    private static final String NOTE = "Work from home approved";
    private static final String HALF_DAY_NOTE = "Work from home approved (half day)";

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final Clock clock;

    public WfhAttendanceMarkingAdapter(AttendanceRecordRepository attendanceRecordRepository,
                                       Clock clock) {
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.clock = clock;
    }

    @Override
    public void markApprovedWfh(WfhAttendanceNotice notice) {
        if (notice == null || isBlank(notice.tenantId()) || isBlank(notice.employeeId())
                || notice.dates() == null) {
            return;
        }
        List<LocalDate> dates = new ArrayList<>();
        for (String raw : notice.dates()) {
            LocalDate parsed = parseOrNull(raw);
            if (parsed != null && !dates.contains(parsed)) {
                dates.add(parsed);
            }
        }
        if (dates.isEmpty()) {
            return;
        }
        LocalDate min = dates.stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate max = dates.stream().max(LocalDate::compareTo).orElseThrow();

        Set<LocalDate> existing = new HashSet<>();
        List<AttendanceRecord> rows = attendanceRecordRepository
                .findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                        notice.tenantId(), notice.employeeId(), min, max);
        if (rows != null) {
            for (AttendanceRecord row : rows) {
                if (row != null && row.getDate() != null) {
                    existing.add(row.getDate());
                }
            }
        }

        LocalDateTime now = LocalDateTime.now(clock);
        for (LocalDate date : dates) {
            if (existing.contains(date)) {
                continue;
            }
            AttendanceRecord record = new AttendanceRecord(
                    notice.tenantId(), notice.employeeId(), date);
            record.setStatus(AttendanceStatus.WFH);
            record.setSource(SOURCE);
            record.setNote(notice.halfDay() ? HALF_DAY_NOTE : NOTE);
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
