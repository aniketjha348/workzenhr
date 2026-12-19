package com.workzenhr.modules.reports.application;

/**
 * Query params for {@code GET /api/v1/tenant/reports/{report}} — port of
 * {@code ReportQuerySchema} ({@code D:\hrms\src\modules\reports\validators\report.schema.ts})
 * extended with the shared population filters (issue #114): department,
 * office location and employment type. All fields optional; {@code format}
 * is {@code "json"} (default) or {@code "csv"}, {@code from}/{@code to} are
 * {@code YYYY-MM-DD} dates, {@code year} is 2020..2100.
 *
 * <p>Population filters only apply to reports whose catalog definition
 * declares {@code population} (headcount, attrition, attendance, leave);
 * payroll runs are tenant-wide and recruitment rows are candidates, so those
 * reports ignore them by design.
 */
public record ReportQuery(String format, String from, String to, Integer year,
                          String departmentId, String locationId, String employmentType) {

    /** Backward-compatible constructor for callers that predate population filters. */
    public ReportQuery(String format, String from, String to, Integer year) {
        this(format, from, to, year, null, null, null);
    }

    public boolean hasPopulationFilters() {
        return notBlank(departmentId) || notBlank(locationId) || notBlank(employmentType);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
