package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * A custom report definition (issue #114). Every field/operator/aggregate is
 * validated against the server-side allowlist before any SQL runs; unknown
 * names are rejected, never silently ignored.
 */
public record CustomReportRequest(
        String entity,
        List<String> columns,
        List<CustomReportFilter> filters,
        String groupBy,
        String aggregate,
        String aggregateField,
        Integer limit) {
}
