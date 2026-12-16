package com.workzenhr.modules.billing.application;

import java.util.List;

/**
 * Port of {@code PlanConfigOverrides} in {@code services/plan-config.server.ts}.
 * Legacy rupee fields are accepted only while the canonical paise fields
 * are omitted. All fields nullable = omitted.
 */
public record PlanConfigOverridesDTO(
        String pricingModel,
        Integer perSeatMonthlyPaise,
        Integer perSeatYearlyPaise,
        Integer includedSeats,
        Integer maxSeats,
        String annualPolicy,
        List<PricingTierDTO> tiers,
        Integer priceMonthly,
        Integer priceYearly,
        Integer maxEmployees) {
}
