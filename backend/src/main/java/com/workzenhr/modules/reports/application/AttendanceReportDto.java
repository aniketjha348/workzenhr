package com.workzenhr.modules.reports.application;

import java.util.List;

/** Port of {@code AttendanceReport} in {@code D:\hrms\src\modules\reports\types.ts}. */
public record AttendanceReportDto(
        List<AttendanceChartPointDto> chart,
        List<AttendanceByEmployeeDto> byEmployee,
        AttendanceSummaryDto summary) {
}
