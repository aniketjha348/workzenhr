package com.workzenhr.modules.auth.application;

/**
 * Razorpay order created for a paid-plan signup — mirrors the TS
 * razorpay-order service result {@code { orderId, amount, currency, keyId,
 * plan, seats }}. {@code amount} is in the smallest currency unit (paise),
 * computed server-side.
 */
public record RazorpayOrderResponse(
        String orderId,
        Long amount,
        String currency,
        String keyId,
        RazorpayPlanInfo plan,
        Integer seats
) {
}
