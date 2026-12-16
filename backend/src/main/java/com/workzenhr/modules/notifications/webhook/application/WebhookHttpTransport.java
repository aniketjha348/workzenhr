package com.workzenhr.modules.notifications.webhook.application;

/**
 * One outbound webhook POST, behind an interface so delivery logic is testable
 * without a network (tests inject a lambda; production uses the JDK
 * {@code HttpClient} implementation in infrastructure). Implementations must
 * apply their own connect/request timeouts and signal transport failures by
 * throwing a {@link RuntimeException} — the delivery service records the
 * failure on the outbox row and schedules the next attempt.
 */
@FunctionalInterface
public interface WebhookHttpTransport {

    /**
     * @param signature lowercase-hex HMAC of {@code payload}, or {@code null}
     *                  for an unsigned delivery (blank subscription secret)
     */
    record Request(String url, String eventType, String deliveryId, String payload, String signature) {
    }

    /** Minimal response view the delivery state machine needs. */
    record Response(int statusCode) {
    }

    Response post(Request request);
}
