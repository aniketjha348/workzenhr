package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/**
 * Billing-owned subscription projected into tenant detail. This is a SUMMARY
 * projection only — no Subscription/Plan entity or canonical DTO is duplicated
 * here (billing module owns those; {@code planId} is a foreign id reference).
 */
public record TenantSubscriptionSummaryDto(
        String id,
        String tenantId,
        String planId,
        String planName,
        String planKey,
        String status,
        String billingCycle,
        Integer seats,
        Instant startedAt,
        Instant trialEndsAt,
        Instant currentPeriodEnd,
        Instant cancelledAt) {
}
