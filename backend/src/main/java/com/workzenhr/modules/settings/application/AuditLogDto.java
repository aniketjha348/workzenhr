package com.workzenhr.modules.settings.application;

import java.time.Instant;

/**
 * Mirrors TS {@code AuditLogDTO} as mapped by the tenant audit-log service
 * (the type itself is homed in platformadmin's types module in TS and
 * re-used read-only). {@code metadata} is deliberately not exposed.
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
