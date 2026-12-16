package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.AttendanceCorrection;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.platform.tenant.CorrectionApprovalSummaryPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attendance-owned adapter for {@link CorrectionApprovalSummaryPort}: turns one
 * punch correction into the inbox line ("Asha Rao · Attendance correction",
 * "2026-12-11 · in 09:12 · out 18:05"). Missing employee/record rows degrade to
 * ids instead of dropping the row from a reviewer's inbox.
 */
@Component
public class CorrectionApprovalSummaryAdapter implements CorrectionApprovalSummaryPort {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final AttendanceCorrectionRepository correctionRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final EmployeeDirectoryPort employeeDirectory;

    public CorrectionApprovalSummaryAdapter(AttendanceCorrectionRepository correctionRepository,
                                            AttendanceRecordRepository attendanceRecordRepository,
                                            EmployeeDirectoryPort employeeDirectory) {
        this.correctionRepository = correctionRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.employeeDirectory = employeeDirectory;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CorrectionApprovalSummary> summarize(String tenantId, String correctionId) {
        if (tenantId == null || correctionId == null) {
            return Optional.empty();
        }
        Optional<AttendanceCorrection> found = correctionRepository.findByIdAndTenantId(correctionId, tenantId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AttendanceCorrection correction = found.get();

        String employeeName = correction.getEmployeeId();
        if (employeeDirectory != null && correction.getEmployeeId() != null) {
            Map<String, EmployeeDirectoryPort.EmployeeSummary> byId =
                    employeeDirectory.summariesById(tenantId, List.of(correction.getEmployeeId()));
            EmployeeDirectoryPort.EmployeeSummary summary =
                    byId == null ? null : byId.get(correction.getEmployeeId());
            if (summary != null && summary.displayName() != null && !summary.displayName().isBlank()) {
                employeeName = summary.displayName();
            }
        }

        String date = null;
        if (correction.getAttendanceId() != null) {
            date = attendanceRecordRepository.findByIdAndTenantId(correction.getAttendanceId(), tenantId)
                    .map(AttendanceRecord::getDate)
                    .map(Object::toString)
                    .orElse(null);
        }

        return Optional.of(new CorrectionApprovalSummary(
                employeeName,
                date,
                format(correction.getRequestedCheckIn()),
                format(correction.getRequestedCheckOut()),
                correction.getReason()));
    }

    private static String format(LocalDateTime value) {
        return value == null ? null : value.format(TIME);
    }
}
