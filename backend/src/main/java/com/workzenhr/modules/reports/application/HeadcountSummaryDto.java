package com.workzenhr.modules.reports.application;

/** {@code HeadcountReport.summary}; {@code attritionRatePct} is a percentage (1 decimal). */
public record HeadcountSummaryDto(long current, long joinsThisYear, long exitsThisYear, double attritionRatePct) {
}
