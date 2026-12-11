package com.workzenhr.modules.reports.application;

/** One row of {@code LeaveReport.byType} (all statuses, requested year). */
public record LeaveByTypeDto(String name, long requests, double days) {
}
