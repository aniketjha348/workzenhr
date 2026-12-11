package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/**
 * Port of {@code AuditLogDTO} in {@code D:\hrms\src\modules\platform-admin\types.ts}.
 * Used for both PlatformAuditLog rows and tenant-audit rows in tenant detail
 * ({@code actorRole} is only present on tenant-audit rows).
 */
public record AuditLogDto(
        String id,
        String actorEmail,
        String actorRole,
        String action,
        String entityType,
        String entityId,
        String summary,
        Instant createdAt) {
}
