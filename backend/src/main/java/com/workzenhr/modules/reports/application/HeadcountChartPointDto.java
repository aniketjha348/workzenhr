package com.workzenhr.modules.reports.application;

/** One month of {@code HeadcountReport.chart} ({@code month} is {@code YYYY-MM}). */
public record HeadcountChartPointDto(String month, long headcount, long joins, long exits) {
}
