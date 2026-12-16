package com.workzenhr.modules.billing.application;

/**
 * Port of the {@code createRazorpaySignupOrder} return value in
 * {@code modules/auth/services/razorpay-order.service.server.ts}:
 * {@code { orderId, amount, currency, keyId, plan:{key,name}, seats }}.
 */
public record RazorpaySignupOrderResponseDTO(
        String orderId,
        long amount,
        String currency,
        String keyId,
        RazorpayOrderPlanDTO plan,
        int seats) {
}
