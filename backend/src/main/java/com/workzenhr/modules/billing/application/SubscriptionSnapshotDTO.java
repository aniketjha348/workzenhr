package com.workzenhr.modules.billing.application;

import java.time.Instant;
import java.util.List;

/**
 * Port of a {@code SubscriptionSnapshot} row as returned by
 * {@code listSnapshots} / {@code repriceSubscription} in
 * {@code services/subscription-snapshot.service.server.ts}
 * ({@code tiers} is the parsed JSON array, kept untyped there).
 */
public record SubscriptionSnapshotDTO(
        String id,
        String reason,
        int planVersion,
        String pricingModel,
        int perSeatMonthlyPaise,
        int perSeatYearlyPaise,
        int includedSeats,
        int maxSeats,
        String annualPolicy,
        List<PricingTierDTO> tiers,
        List<String> modules,
        String createdByEmail,
        Instant createdAt) {
}
