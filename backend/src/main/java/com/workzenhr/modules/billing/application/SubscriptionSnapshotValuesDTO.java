package com.workzenhr.modules.billing.application;

/**
 * Port of {@code SubscriptionSnapshotValues} in
 * {@code services/plan-config.server.ts}: values frozen into a new
 * {@code SubscriptionSnapshot} row (reason/ids are added by the caller).
 */
public record SubscriptionSnapshotValuesDTO(
        int planVersion,
        String pricingModel,
        int perSeatMonthlyPaise,
        int perSeatYearlyPaise,
        int includedSeats,
        int maxSeats,
        String annualPolicy,
        String tiersJson,
        String modules) {
}
