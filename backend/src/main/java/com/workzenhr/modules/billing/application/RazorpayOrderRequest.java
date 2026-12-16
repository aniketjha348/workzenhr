package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code RazorpayOrderSchema} ({@code modules/auth/validators/auth.schema.ts}):
 * {@code POST /api/v1/auth/razorpay-order} body. The route itself lives in
 * the auth module; billing owns the priced order creation (see
 * {@code RazorpayOrderService}).
 */
public record RazorpayOrderRequest(
        @NotBlank @Size(min = 2, max = 30) String planKey,
        @Min(1) @Max(10_000) int seats) {
}
