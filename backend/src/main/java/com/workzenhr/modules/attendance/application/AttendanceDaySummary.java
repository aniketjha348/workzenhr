package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/** One {@code perDay} entry of GET /attendance/summary. */
public record AttendanceDaySummary(
        LocalDate date,
        Integer present,
        Integer late,
        Integer absent,
        Integer onLeave,
        Integer halfDay,
        Integer holiday) {
}
