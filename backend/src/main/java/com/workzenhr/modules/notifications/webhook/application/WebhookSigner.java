package com.workzenhr.modules.notifications.webhook.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 signing for webhook payloads (lowercase hex), the same primitive
 * shape as the Razorpay webhook verification documented in
 * {@code modules/billing/application/RazorpayService} — here we sign outbound
 * bodies instead of verifying inbound ones. The signed bytes are the stored
 * payload verbatim (UTF-8); receivers recompute over the raw request body.
 */
public final class WebhookSigner {

    private WebhookSigner() {
    }

    /**
     * Lowercase-hex {@code HMAC-SHA256(payload, secret)}, or {@code null} when
     * the secret is blank (unsigned delivery — no signature header is sent).
     */
    public static String hmacSha256Hex(String secret, String payload) {
        if (secret == null || secret.isBlank()) {
            return null;
        }
        String body = payload == null ? "" : payload;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
