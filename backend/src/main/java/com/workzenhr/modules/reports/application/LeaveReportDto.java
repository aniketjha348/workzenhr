package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Port of {@code LeaveReport} in {@code D:\hrms\src\modules\reports\types.ts}.
 * Preserve TS semantics: {@code byType} counts every status, {@code byMonth}
 * counts APPROVED only.
 */
public record LeaveReportDto(List<LeaveByTypeDto> byType, List<LeaveByMonthDto> byMonth, long pending) {
}
