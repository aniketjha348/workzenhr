package com.workzenhr.modules.reports.application;

import java.util.List;

/** Port of {@code AttritionReport} in {@code D:\hrms\src\modules\reports\types.ts}. */
public record AttritionReportDto(
        List<AttritionChartPointDto> chart,
        List<AttritionByDepartmentDto> byDepartment,
        AttritionSummaryDto summary) {
}
