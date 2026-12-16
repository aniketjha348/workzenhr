package com.workzenhr.modules.reports.application;

/**
 * Local projection of platform-admin's {@code AuditLogDTO}
 * ({@code D:\hrms\src\modules\platform-admin\types.ts}) for the overview recent
 * activity feed (latest 8, only with {@code audit:read}). TODO: replace with the
 * platform-admin/audit read contract once it exists; never import it here.
 */
public record OverviewActivityDto(
        String id,
        String actorEmail,
        String actorRole,
        String action,
        String entityType,
        String entityId,
        String summary,
        String createdAt) {
}
