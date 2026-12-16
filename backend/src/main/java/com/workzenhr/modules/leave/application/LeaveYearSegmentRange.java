package com.workzenhr.modules.leave.application;

/**
 * Port of TS {@code LeaveYearSegmentRange} (calculators/leave-year.ts):
 * one leave-year slice of a split date range (YYYY-MM-DD strings).
 */
public record LeaveYearSegmentRange(Integer year, String startDate, String endDate) {
}
