package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Saved reports visible to the actor plus the role codes a report may be
 * shared with ({@code shareableRoles} drives the share picker).
 */
public record SavedReportListResponse(List<SavedReportRowDto> rows, List<String> shareableRoles) {
}
