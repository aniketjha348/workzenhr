package com.workzenhr.modules.billing.application;

import java.time.Instant;

/** Port of {@code SubscriptionDTO} in {@code types.ts}. */
public record SubscriptionDTO(
        String id,
        String tenantId,
        String tenantName,
        String tenantSlug,
        String planId,
        String planName,
        String planKey,
        String status,
        String billingCycle,
        int seats,
        Instant startedAt,
        Instant trialEndsAt,
        Instant currentPeriodEnd,
        Instant cancelledAt) {
}
