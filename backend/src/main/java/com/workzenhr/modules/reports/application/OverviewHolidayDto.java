package com.workzenhr.modules.reports.application;

/**
 * Local projection of the attendance module's {@code HolidayDTO}
 * ({@code D:\hrms\src\modules\attendance\types.ts}) for upcoming holidays
 * (next 3). TODO: replace with the attendance module's read contract once it
 * exists; never import it here.
 */
public record OverviewHolidayDto(String id, String name, String date, String type) {
}
