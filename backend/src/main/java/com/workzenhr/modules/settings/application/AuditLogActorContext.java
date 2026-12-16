package com.workzenhr.modules.settings.application;

/** Mirrors TS {@code AuditLogActorContext}: the audit viewer is tenant-scoped only. */
public record AuditLogActorContext(String tenantId) {
}
