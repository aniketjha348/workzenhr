package com.workzenhr.modules.reports.application;

/** {@code AttendanceReport.summary} — totals over the requested from/to window. */
public record AttendanceSummaryDto(
        long presentDays, long lateDays, long absentDays, long onLeaveDays, long overtimeMinutes) {
}
