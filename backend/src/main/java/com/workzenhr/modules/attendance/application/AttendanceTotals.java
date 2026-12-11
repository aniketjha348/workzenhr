package com.workzenhr.modules.attendance.application;

/** Status totals block of GET /attendance/summary (the {@code totals} object). */
public record AttendanceTotals(
        Integer present, Integer late, Integer absent, Integer onLeave, Integer halfDay, Integer holiday) {
}
