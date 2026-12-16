package com.workzenhr.modules.reports.application;

/** One month of {@code AttritionReport.chart} ({@code month} is {@code YYYY-MM}). */
public record AttritionChartPointDto(String month, long exits) {
}
