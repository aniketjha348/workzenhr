package com.workzenhr.modules.platformadmin.application;

import java.util.List;

/**
 * Port of the {@code getTenantDetail} return shape
 * ({@code tenant-query.service.server.ts} / {@code TenantDetailPayload} in UI).
 * {@code subscription} is null when the tenant has none (billing-owned, by id).
 */
public record TenantDetailDto(
        TenantDto tenant,
        TenantSubscriptionSummaryDto subscription,
        TenantStatsDto stats,
        List<TenantPaymentSummaryDto> payments,
        TenantUsersDto users,
        List<AuditLogDto> auditLogs) {
}
