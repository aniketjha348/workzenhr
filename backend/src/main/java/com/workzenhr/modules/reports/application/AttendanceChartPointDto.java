package com.workzenhr.modules.reports.application;

/** One day of {@code AttendanceReport.chart}; {@code presentPct} is a percentage (1 decimal). */
public record AttendanceChartPointDto(String date, double presentPct) {
}
