package com.workzenhr.modules.billing.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Razorpay webhook processing (BILL-01). Signature first, then a small,
 * explicit event switch:
 * <ul>
 *   <li>{@code payment.captured} (and {@code order.paid} carrying a payment
 *       entity): settle the matching PENDING renewal invoice exactly once and
 *       extend the subscription period;</li>
 *   <li>{@code payment.failed}: record the failure on the PENDING invoice so
 *       operators recover by creating a fresh order;</li>
 *   <li>everything else: ignored.</li>
 * </ul>
 *
 * <p>No event row is written for an invalid signature. Replays are safe: the
 * settlement claim only succeeds once per gateway payment id, so a repeated
 * event returns IGNORED without extending the period twice.
 */
@Service
public class RazorpayWebhookServiceImpl implements RazorpayWebhookService {

    private static final Logger log = LoggerFactory.getLogger(RazorpayWebhookServiceImpl.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RazorpayService razorpayService;
    private final SubscriptionService subscriptionService;

    public RazorpayWebhookServiceImpl(RazorpayService razorpayService,
                                      SubscriptionService subscriptionService) {
        this.razorpayService = razorpayService;
        this.subscriptionService = subscriptionService;
    }

    @Override
    public RazorpayWebhookResult handle(String rawBody, String signature) {
        if (razorpayService == null
                || !razorpayService.verifyWebhookSignature(rawBody, signature)) {
            // Never parse or persist an unverified body.
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "Invalid webhook signature.");
        }
        JsonNode event;
        try {
            event = JSON.readTree(rawBody);
        } catch (Exception ex) {
            log.warn("Razorpay webhook body could not be parsed; ignored.");
            return new RazorpayWebhookResult(null, "IGNORED");
        }
        String eventType = text(event.path("event"));
        JsonNode payment = event.path("payload").path("payment").path("entity");
        switch (eventType == null ? "" : eventType) {
            case "payment.captured":
            case "order.paid": {
                String orderId = text(payment.path("order_id"));
                String paymentId = text(payment.path("id"));
                long amount = payment.path("amount").asLong(0);
                if (orderId == null || paymentId == null) {
                    // order.paid without a payment entity: payment.captured
                    // will carry the settlement facts.
                    return new RazorpayWebhookResult(eventType, "IGNORED");
                }
                boolean settled = subscriptionService != null
                        && subscriptionService.settleVerifiedRenewal(orderId, paymentId, amount);
                return new RazorpayWebhookResult(eventType, settled ? "SETTLED" : "IGNORED");
            }
            case "payment_link.paid": {
                JsonNode link = event.path("payload").path("payment_link").path("entity");
                String linkId = text(link.path("id"));
                JsonNode chosen = firstPaymentWithId(link.path("payments"));
                String paymentId = chosen == null ? null : text(chosen.path("payment_id"));
                long amount = chosen == null ? 0 : chosen.path("amount").asLong(0);
                if (linkId == null || paymentId == null) {
                    return new RazorpayWebhookResult(eventType, "IGNORED");
                }
                boolean settled = subscriptionService != null
                        && subscriptionService.settleVerifiedRenewal(linkId, paymentId, amount);
                return new RazorpayWebhookResult(eventType, settled ? "SETTLED" : "IGNORED");
            }
            case "payment.failed": {
                String orderId = text(payment.path("order_id"));
                String reason = text(payment.path("error_description"));
                boolean recorded = subscriptionService != null
                        && subscriptionService.markRenewalPaymentFailed(orderId, reason);
                return new RazorpayWebhookResult(eventType, recorded ? "RECORDED" : "IGNORED");
            }
            default:
                return new RazorpayWebhookResult(eventType, "IGNORED");
        }
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** First payment element that actually carries a payment id (amount comes from it). */
    private static JsonNode firstPaymentWithId(JsonNode payments) {
        if (payments == null || !payments.isArray()) {
            return null;
        }
        for (JsonNode payment : payments) {
            if (text(payment.path("payment_id")) != null) {
                return payment;
            }
        }
        return null;
    }
}
