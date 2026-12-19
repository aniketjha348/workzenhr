package com.workzenhr.modules.reports.application;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One saved report as seen by an actor (issue #114). {@code canEdit} is true
 * for the creator and tenant owners; {@code sharedWithMe} is true when the
 * actor got access through a shared role rather than ownership.
 */
public record SavedReportRowDto(
        String id,
        String name,
        String description,
        SavedReportDefinitionDto definition,
        List<String> sharedRoles,
        boolean pinned,
        String createdByEmail,
        String createdByUserId,
        boolean canEdit,
        boolean sharedWithMe,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
