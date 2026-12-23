package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/**
 * Port of {@code TenantDTO} in {@code D:\hrms\src\modules\platform-admin\types.ts}.
 * {@code employeeCount}/{@code planName}/{@code planKey}/{@code subscriptionStatus}/
 * {@code currentPeriodEnd} are enrichment fields (plan/subscription are billing-owned,
 * supplied by id/projection in the future impl); they are null when not loaded.
 */
public record TenantDto(
        String id,
        String name,
        String slug,
        String status,
        String ownerName,
        String ownerEmail,
        String industry,
        String companySize,
        String logoText,
        String brandColor,
        String customDomain,
        boolean domainVerified,
        String about,
        Instant createdAt,
        Instant suspendedAt,
        Instant deletedAt,
        Long employeeCount,
        String planName,
        String planKey,
        String subscriptionStatus,
        Instant currentPeriodEnd) {
}
