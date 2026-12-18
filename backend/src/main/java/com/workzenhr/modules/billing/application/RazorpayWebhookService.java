package com.workzenhr.modules.billing.application;

/**
 * Inbound Razorpay webhook handling (BILL-01).
 *
 * <p>Security contract: the raw request body and the {@code X-Razorpay-Signature}
 * header are verified with the webhook secret BEFORE anything is parsed or
 * written; an invalid/missing signature is 401 and no state changes. Processing
 * is idempotent through the payment settlement claim (unique gateway payment
 * id), so replays and duplicate events are safe no-ops.
 */
public interface RazorpayWebhookService {

    /**
     * Verifies and processes one webhook call.
     *
     * @throws com.workzenhr.common.BusinessException 401 for an invalid
     *         signature; unparseable payloads are ignored (200)
     */
    RazorpayWebhookResult handle(String rawBody, String signature);
}
