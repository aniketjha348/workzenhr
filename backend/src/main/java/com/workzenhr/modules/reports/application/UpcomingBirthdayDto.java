package com.workzenhr.modules.reports.application;

/** Next-30-days birthday row (max 5, tenant timezone — TS {@code nextBirthday}). */
public record UpcomingBirthdayDto(String employeeId, String name, String date, int turning) {
}
