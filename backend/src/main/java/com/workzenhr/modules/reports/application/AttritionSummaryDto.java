package com.workzenhr.modules.reports.application;

/** {@code AttritionReport.summary}; {@code avgTenureMonths} is 1-decimal months. */
public record AttritionSummaryDto(long exits12m, double avgTenureMonths) {
}
