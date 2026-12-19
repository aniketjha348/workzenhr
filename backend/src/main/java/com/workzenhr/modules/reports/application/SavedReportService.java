package com.workzenhr.modules.reports.application;

import com.workzenhr.modules.auth.application.CurrentUser;

/**
 * Saved report library (issue #114): named definitions shared by role,
 * re-run and exported through the same validated builder path as ad-hoc
 * reports. Every method takes the resolved actor; the service applies
 * visibility (creator, shared role or owner) and never trusts a tenant id
 * from the request.
 */
public interface SavedReportService {

    SavedReportListResponse list(CurrentUser actor);

    SavedReportRowDto create(CurrentUser actor, SavedReportRequest request);

    SavedReportRowDto update(CurrentUser actor, String id, SavedReportRequest request);

    SavedReportDeleteResponse delete(CurrentUser actor, String id);

    CustomReportResultDto run(CurrentUser actor, String id);

    SavedReportExportDto exportCsv(CurrentUser actor, String id);
}
