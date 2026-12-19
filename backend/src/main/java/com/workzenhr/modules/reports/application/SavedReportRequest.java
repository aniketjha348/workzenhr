package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Create/update payload for a saved report (issue #114). {@code sharedRoles}
 * null or empty keeps the report private to its creator; {@code pinned} is
 * the delivery stand-in until a scheduler exists.
 */
public record SavedReportRequest(
        String name,
        String description,
        List<String> sharedRoles,
        Boolean pinned,
        SavedReportDefinitionDto definition) {
}
