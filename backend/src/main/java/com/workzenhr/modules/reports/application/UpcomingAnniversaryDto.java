package com.workzenhr.modules.reports.application;

/** Next-30-days work-anniversary row (max 5, tenant timezone — TS {@code workAnniversary}). */
public record UpcomingAnniversaryDto(String employeeId, String name, String date, int years) {
}
