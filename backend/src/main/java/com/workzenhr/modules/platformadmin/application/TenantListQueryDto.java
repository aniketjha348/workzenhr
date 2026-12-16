package com.workzenhr.modules.platformadmin.application;

/**
 * Port of {@code TenantListQuerySchema} ({@code validators/tenant.schema.ts}).
 * {@code status}: ACTIVE | SUSPENDED | DELETED (null = all non-deleted in TS).
 * {@code planKey} filters via billing-owned subscriptions (by tenant id only).
 */
public record TenantListQueryDto(
        String search,
        String status,
        String planKey,
        int page,
        int pageSize) {
}
