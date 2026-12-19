package com.workzenhr.modules.reports.application;

/**
 * Custom report builder (issue #114): backend-driven field allowlist, safe
 * filtering/grouping/aggregation, and small-cohort suppression. Tenant scope
 * always comes from the server-side session ({@link ReportTenant}), never
 * from the definition.
 */
public interface CustomReportService {

    /** Entities/fields/operators/aggregates the UI may offer. */
    ReportBuilderMetadataResponse metadata();

    /** Runs a validated definition and returns at most the hard row cap. */
    CustomReportResultDto run(CustomReportRequest request);

    /** Validates a definition against the allowlist without touching the database. */
    void validate(CustomReportRequest request);

    /** CSV of a complete (non-truncated) result; used by audited exports. */
    String exportCsv(CustomReportRequest request);
}
