package com.workzenhr.modules.billing.application;

import java.time.Instant;

/**
 * Port of {@code SubscriptionAccess} in {@code calculators/subscription-policy.ts}.
 * When invalid, {@code reason} is CANCELLED | EXPIRED | PERIOD_ENDED.
 */
public record SubscriptionAccessDTO(boolean valid, String reason, Instant endedAt) {

    public static SubscriptionAccessDTO validAccess() {
        return new SubscriptionAccessDTO(true, null, null);
    }

    public static SubscriptionAccessDTO invalidAccess(String reason, Instant endedAt) {
        return new SubscriptionAccessDTO(false, reason, endedAt);
    }
}
