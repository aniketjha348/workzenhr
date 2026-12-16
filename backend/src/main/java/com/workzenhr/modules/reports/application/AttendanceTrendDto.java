package com.workzenhr.modules.reports.application;

/** One day of the 14-day {@code attendanceTrend}; present folds PRESENT+LATE+HALF_DAY. */
public record AttendanceTrendDto(String date, long present, long absent, long onLeave) {
}
