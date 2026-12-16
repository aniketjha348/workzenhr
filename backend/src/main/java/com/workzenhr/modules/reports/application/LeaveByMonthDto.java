package com.workzenhr.modules.reports.application;

/** One row of {@code LeaveReport.byMonth} (APPROVED days only; month 1..12). */
public record LeaveByMonthDto(int month, double days) {
}
