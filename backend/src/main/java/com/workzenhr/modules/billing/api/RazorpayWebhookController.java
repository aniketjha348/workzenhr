package com.workzenhr.modules.billing.api;

import com.workzenhr.modules.billing.application.RazorpayWebhookResult;
import com.workzenhr.modules.billing.application.RazorpayWebhookService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Razorpay webhook receiver (BILL-01): {@code POST /api/v1/billing/razorpay/webhook}.
 *
 * <p>No session, tenant or permission gate: the gateway authenticates with the
 * HMAC signature over the raw body, which
 * {@link RazorpayWebhookService#handle} verifies before parsing. An invalid
 * signature is 401 with no side effects; processed/duplicate/unknown events are
 * 200 so the gateway stops retrying. A processing exception surfaces as 5xx so
 * Razorpay retries the delivery (settlement is idempotent).
 */
@RestController
@RequestMapping("/api/v1/billing/razorpay")
public class RazorpayWebhookController {

    private final RazorpayWebhookService razorpayWebhookService;

    public RazorpayWebhookController(RazorpayWebhookService razorpayWebhookService) {
        this.razorpayWebhookService = razorpayWebhookService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Map<String, Object>> webhook(
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        RazorpayWebhookResult result = razorpayWebhookService.handle(rawBody, signature);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("received", true);
        body.put("eventType", result.eventType());
        body.put("outcome", result.outcome());
        return ResponseEntity.ok(body);
    }
}
