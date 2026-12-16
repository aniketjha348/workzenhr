package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Paid-plan signup checkout body — mirrors TS {@code RazorpayOrderSchema}.
 * The amount is always computed server-side from the plan table; the client
 * only names the plan and seat count.
 */
public record RazorpayOrderRequest(
        @NotBlank @Size(min = 2, max = 30) String planKey,
        @NotNull @Min(1) @Max(10_000) Integer seats
) {
}
