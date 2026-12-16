package com.workzenhr.modules.billing.application;

import java.util.List;

/**
 * Port of {@code PlanDTO} in {@code types.ts}. {@code modules} is null when
 * the stored column is NULL (uninitialized); {@code modulesInitialized}
 * mirrors {@code TS modules !== null}.
 */
public record PlanDTO(
        String id,
        String key,
        String name,
        String description,
        int priceMonthly,
        int priceYearly,
        int maxEmployees,
        List<String> features,
        boolean isActive,
        boolean isPopular,
        int sortOrder,
        String pricingModel,
        int perSeatMonthlyPaise,
        int perSeatYearlyPaise,
        int includedSeats,
        int maxSeats,
        String annualPolicy,
        List<PricingTierDTO> tiers,
        List<String> modules,
        boolean modulesInitialized,
        Integer version) {
}
