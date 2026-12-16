package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** Port of {@code SubscriptionPatchSchema} ({@code validators/subscription.schema.ts}). */
public record SubscriptionPatchRequest(
        @Size(min = 2, max = 40) String planKey,
        String status,
        String billingCycle,
        @Min(1) @Max(100_000) Integer seats) {
}
