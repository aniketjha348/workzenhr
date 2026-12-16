package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Port of {@code PlanCreateSchema} ({@code validators/plan.schema.ts}).
 * Optional fields are {@code null}/absent in TS; boxed types preserve that.
 */
public record PlanCreateRequest(
        @NotBlank @Size(min = 3, max = 30)
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$", message = "Key must be lowercase letters, numbers and hyphens.")
        String key,
        @NotBlank @Size(min = 2, max = 60) String name,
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
        Boolean isPopular,
        @Min(0) @Max(999) Integer sortOrder) {
}
