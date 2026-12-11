package com.workzenhr.modules.billing.application;

/** Port of {@code PricingTier} in {@code calculators/pricing-core.ts}. */
public record PricingTierDTO(int fromSeats, Integer toSeats, int perSeatMonthlyPaise) {
}
