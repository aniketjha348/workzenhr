package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Port of {@code PlanPatchSchema} ({@code validators/plan.schema.ts}).
 * Every field optional; {@code null} = omitted (preserve stored value).
 * Note: an explicit JSON {@code null} cannot be told apart from omission
 * here - the TS service relies on the same distinction via zod.
 */
public record PlanPatchRequest(
        @Size(min = 2, max = 60) String name,
        @Size(max = 200) String description,
        String pricingModel,
        @Min(0) @Max(100_000_000) Integer perSeatMonthlyPaise,
        @Min(0) @Max(1_000_000_000) Integer perSeatYearlyPaise,
        @Min(0) @Max(1_000_000) Integer includedSeats,
        @Min(1) @Max(1_000_000) Integer maxSeats,
        String annualPolicy,
        @Size(max = 10) List<PricingTierDTO> tiers,
        @Size(max = 50) List<@Size(max = 40) String> modules,
        @Min(0) @Max(1_000_000) Integer priceMonthly,
        @Min(0) @Max(10_000_000) Integer priceYearly,
        @Min(1) @Max(1_000_000) Integer maxEmployees,
        @Size(max = 20) List<@Size(min = 1, max = 80) String> features,
        Boolean isActive,
        Boolean isPopular,
        @Min(0) @Max(999) Integer sortOrder) {
}
