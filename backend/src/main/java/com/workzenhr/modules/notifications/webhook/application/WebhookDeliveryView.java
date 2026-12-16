package com.workzenhr.modules.notifications.webhook.application;

import java.time.Instant;

/**
 * Read view of one outbox delivery row, for the subscription deliveries
 * endpoint. Deliberately has NO {@code payload} component: payloads can be
 * large and may carry sensitive HR facts, and the admin surface only needs
 * delivery health (status / attempts / last error / timestamps).
 */
public record WebhookDeliveryView(
        String id,
        String subscriptionId,
        String eventType,
        String status,
        int attemptCount,
        String lastError,
        Integer lastResponseStatus,
        Instant lastAttemptAt,
        Instant nextAttemptAt,
        Instant deliveredAt,
        Instant createdAt
) {
}
