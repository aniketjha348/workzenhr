package com.workzenhr.modules.billing.application;

/** Port of {@code PlanPricing} in {@code calculators/pricing-core.ts}. */
public record PlanPricingDTO(
        String pricingModel,
        int perSeatMonthlyPaise,
        int perSeatYearlyPaise,
        int includedSeats,
        int maxSeats,
        String annualPolicy,
        java.util.List<PricingTierDTO> tiers) {
}
