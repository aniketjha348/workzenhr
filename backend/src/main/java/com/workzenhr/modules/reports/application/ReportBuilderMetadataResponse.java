package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Builder metadata (issue #114): the entities/fields a tenant may query, the
 * supported filter operators and aggregates, and the cohort threshold applied
 * to grouped aggregates. {@code maxRows} is the hard row cap; a result that
 * hits it is flagged truncated and the UI refuses to export it as "complete".
 */
public record ReportBuilderMetadataResponse(
        List<ReportEntityDto> entities,
        List<String> operators,
        List<String> aggregates,
        List<String> shareableRoles,
        int minCohortSize,
        int maxRows) {
}
