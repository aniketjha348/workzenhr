package com.workzenhr.modules.reports.application;

import java.util.List;

/** Port of {@code HeadcountReport} in {@code D:\hrms\src\modules\reports\types.ts}. */
public record HeadcountReportDto(
        List<HeadcountChartPointDto> chart,
        List<DepartmentCountDto> byDepartment,
        HeadcountSummaryDto summary) {
}
