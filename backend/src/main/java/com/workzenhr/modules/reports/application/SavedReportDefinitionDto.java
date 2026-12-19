package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * The stored definition of a saved report (issue #114). Same shape as
 * {@link CustomReportRequest}; kept as a separate record so the saved-report
 * JSON stays stable even if the ad-hoc request grows transport-only fields.
 */
public record SavedReportDefinitionDto(
        String entity,
        List<String> columns,
        List<CustomReportFilter> filters,
        String groupBy,
        String aggregate,
        String aggregateField,
        Integer limit) {

    /** Reuses the exact validation path of an ad-hoc run. */
    public CustomReportRequest toRequest() {
        return new CustomReportRequest(entity, columns, filters, groupBy, aggregate, aggregateField, limit);
    }
}
