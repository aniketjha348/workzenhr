package com.workzenhr.modules.platformadmin.application;

/** Port of {@code PlatformAuditLogListQuerySchema} ({@code validators/audit-log.schema.ts}). */
public record PlatformAuditLogListQueryDto(
        String search,
        String actor,
        int page,
        int pageSize) {
}
