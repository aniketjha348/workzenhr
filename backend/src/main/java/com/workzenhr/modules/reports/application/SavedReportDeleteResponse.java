package com.workzenhr.modules.reports.application;

/** Delete acknowledgement for a saved report (issue #114). */
public record SavedReportDeleteResponse(String id, boolean deleted) {
}
