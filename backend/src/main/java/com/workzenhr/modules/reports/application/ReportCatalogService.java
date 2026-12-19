package com.workzenhr.modules.reports.application;

/**
 * Read-only report library catalog (issue #114). Lists the reports this
 * module really serves, grouped by category, with the parameters each one
 * actually honours so the UI can render one shared parameter bar instead of
 * per-screen guesses.
 */
public interface ReportCatalogService {

    ReportCatalogResponse catalog();
}
