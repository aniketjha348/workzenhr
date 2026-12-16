package com.workzenhr.modules.reports.application;

/**
 * Query params for {@code GET /api/v1/tenant/reports/{report}} — port of
 * {@code ReportQuerySchema} ({@code D:\hrms\src\modules\reports\validators\report.schema.ts}).
 * All fields optional; {@code format} is {@code "json"} (default) or {@code "csv"},
 * {@code from}/{@code to} are {@code YYYY-MM-DD} dates, {@code year} is 2020..2100.
 */
public record ReportQuery(String format, String from, String to, Integer year) {
}
