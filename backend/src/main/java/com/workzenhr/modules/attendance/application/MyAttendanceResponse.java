package com.workzenhr.modules.attendance.application;

import java.util.List;

/** GET /attendance/me payload: {@code { month, records, summary }}. */
public record MyAttendanceResponse(
        String month, List<AttendanceRecordDTO> records, MyAttendanceSummary summary) {
}
