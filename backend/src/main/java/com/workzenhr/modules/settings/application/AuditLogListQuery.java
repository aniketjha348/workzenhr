package com.workzenhr.modules.settings.application;

/**
 * Mirrors TS {@code AuditLogListQuerySchema}: {@code search} optional
 * (trimmed, max 120), {@code page} min 1 default 1, {@code pageSize}
 * 1..100 default 20. Defaults are applied by the controller's
 * {@code @RequestParam} defaults; the service assumes a valid query.
 */
public record AuditLogListQuery(String search, int page, int pageSize) {
}
