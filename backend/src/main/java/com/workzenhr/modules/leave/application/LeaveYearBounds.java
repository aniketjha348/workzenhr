package com.workzenhr.modules.leave.application;

/**
 * Port of the TS leave-year bounds result (calculators/leave-year.ts):
 * inclusive YYYY-MM-DD bounds of one leave year.
 */
public record LeaveYearBounds(String start, String end) {
}
