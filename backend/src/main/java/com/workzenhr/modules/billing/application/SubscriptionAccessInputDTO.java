package com.workzenhr.modules.billing.application;

import java.time.Instant;

/**
 * Port of the {@code subscriptionAccess} input in
 * {@code calculators/subscription-policy.ts}. {@code now} nullable = use the
 * current instant (impl-side).
 */
public record SubscriptionAccessInputDTO(
        String status,
        Instant currentPeriodEnd,
        Instant cancelledAt,
        Instant now) {
}
