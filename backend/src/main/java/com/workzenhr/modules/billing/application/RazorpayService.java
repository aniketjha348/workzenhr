package com.workzenhr.modules.billing.application;

/**
 * Razorpay gateway client — port of {@code services/razorpay.server.ts}
 * (no SDK; HMAC-SHA256 signature checks; credentials from the environment
 * only: {@code RAZORPAY_KEY_ID}, {@code RAZORPAY_KEY_SECRET},
 * {@code RAZORPAY_WEBHOOK_SECRET}).
 *
 * <p>Decision notes only — no fake logic here (see MODULE.md Risks):
 * {@code createOrder} rejects amounts under 100 paise; checkout signature
 * is {@code HMAC(order_id|payment_id, key_secret)}; webhook signature is
 * {@code HMAC(rawBody, webhook_secret)}. The signup-order entry point used
 * by {@code POST /api/v1/auth/razorpay-order} is {@link RazorpayOrderService}.
 * This interface performs real HTTP calls in the impl layer
 * (infrastructure client) — it must never fabricate a PAID state.
 */
public interface RazorpayService {

    boolean razorpayConfigured();

    /** Public checkout key id (safe to send to the browser). */
    String publicKeyId();

    RazorpayOrderDTO createOrder(CreateRazorpayOrderRequestDTO request);

    /**
     * Creates a hosted payment link. The returned {@code shortUrl} is the
     * gateway-hosted page (no embedded checkout script, no CSP change).
     */
    RazorpayPaymentLinkDTO createPaymentLink(CreatePaymentLinkRequestDTO request);

    RazorpayPaymentDTO fetchPayment(String paymentId);

    boolean verifyPaymentSignature(String orderId, String paymentId, String signature);

    /**
     * Verifies the query parameters Razorpay appends to a payment-link
     * callback: {@code HMAC_SHA256(key_secret, linkId|referenceId|status|paymentId)}.
     */
    boolean verifyPaymentLinkSignature(String linkId, String referenceId, String linkStatus,
                                       String paymentId, String signature);

    boolean verifyWebhookSignature(String rawBody, String signature);
}
