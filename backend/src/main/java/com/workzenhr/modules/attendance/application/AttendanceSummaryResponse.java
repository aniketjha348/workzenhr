package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;
import java.util.List;

/** GET /attendance/summary payload: {@code { from, to, perDay, perEmployee, totals }}. */
public record AttendanceSummaryResponse(
        LocalDate from,
        LocalDate to,
        List<AttendanceDaySummary> perDay,
        List<AttendanceEmployeeSummary> perEmployee,
        AttendanceTotals totals) {
}
