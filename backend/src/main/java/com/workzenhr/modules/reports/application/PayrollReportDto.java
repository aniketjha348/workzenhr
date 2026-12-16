package com.workzenhr.modules.reports.application;

import java.util.List;

/** Port of {@code PayrollReport} in {@code D:\hrms\src\modules\reports\types.ts}. */
public record PayrollReportDto(List<PayrollByMonthDto> byMonth, PayrollSummaryDto summary) {
}
