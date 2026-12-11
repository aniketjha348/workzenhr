package com.workzenhr.modules.billing.application;

/**
 * Signup checkout order — port of
 * {@code modules/auth/services/razorpay-order.service.server.ts}
 * ({@code createRazorpaySignupOrder}), the domain operation behind
 * {@code POST /api/v1/auth/razorpay-order}.
 *
 * <p>Rules the impl must keep: amount is always computed server-side from
 * the active plan row (canonical per-seat paise, legacy rupee fallback) —
 * never trusted from the UI; free plans are rejected; the route-side gates
 * in TS (marketing-host surface check, IP rate limit 20/hour,
 * payments-configured reject) belong to the auth foundation layer and are
 * NOT reproduced here (see MODULE.md).
 */
public interface RazorpayOrderService {

    RazorpaySignupOrderResponseDTO createRazorpaySignupOrder(RazorpayOrderRequest request);
}
