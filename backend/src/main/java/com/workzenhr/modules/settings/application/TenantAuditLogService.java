package com.workzenhr.modules.settings.application;

/**
 * Tenant audit-log viewer — port of TS {@code audit-log.service.server}
 * ({@code listTenantAuditLogs}). The {@code audit:read} permission gate is
 * enforced by the API layer (TS {@code requireTenantContext}); listing is
 * newest-first, optionally filtered by a case-insensitive search over
 * summary / action / actorEmail.
 */
public interface TenantAuditLogService {

    AuditLogListDto listTenantAuditLogs(AuditLogActorContext context, AuditLogListQuery query);
}
