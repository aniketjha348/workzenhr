package com.workzenhr.modules.billing.application;

import java.util.List;

/** Port of {@code PlanConfig} in {@code services/plan-config.server.ts}. */
public record PlanConfigDTO(
        String pricingModel,
        int perSeatMonthlyPaise,
        int perSeatYearlyPaise,
        int includedSeats,
        int maxSeats,
        String annualPolicy,
        List<PricingTierDTO> tiers) {
}
