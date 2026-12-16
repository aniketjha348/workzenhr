package com.workzenhr.platform.tenant;

/**
 * Foundation port for self-serve signup checkout: creates a gateway order
 * for the selected paid plan at its server-side per-seat price. Owned by the
 * auth module (signup flow) and implemented in the billing module's
 * infrastructure package so auth never imports billing (ArchUnit).
 *
 * <p>Fail-closed semantics: when the payment gateway is not configured the
 * implementation throws {@code BusinessException("PAYMENTS_NOT_CONFIGURED", 503)}.
 * Unknown/inactive plan → 404 {@code PLAN_NOT_FOUND}; free plan → 422
 * {@code FREE_PLAN}; gateway rejection → 502 {@code PAYMENT_GATEWAY_ERROR}.
 * Never fabricates an order id.</p>
 */
public interface SignupPaymentPort {

    /** Checkout order facts for the browser (Razorpay checkout). */
    record SignupOrder(String orderId, long amountPaise, String currency, String keyId,
                       String planKey, String planName, int seats) {
    }

    /** Creates a gateway order for {@code planKey} × {@code seats}. */
    SignupOrder createSignupOrder(String planKey, int seats);
}
