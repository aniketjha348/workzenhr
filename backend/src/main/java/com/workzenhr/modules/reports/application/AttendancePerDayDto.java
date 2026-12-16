package com.workzenhr.modules.reports.application;

/** One day of {@code perDay} (exact statuses; server-only field, see OverviewDto). */
public record AttendancePerDayDto(String date, long present, long late, long absent, long onLeave, long halfDay) {
}
