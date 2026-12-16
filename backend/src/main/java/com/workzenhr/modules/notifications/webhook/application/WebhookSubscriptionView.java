package com.workzenhr.modules.notifications.webhook.application;

import java.time.Instant;

/**
 * Read view of a subscription. Deliberately has NO secret component: the
 * signing secret is returned exactly once, in {@link WebhookSubscriptionCreated}.
 */
public record WebhookSubscriptionView(
        String id,
        String name,
        String eventType,
        String targetUrl,
        boolean active,
        String createdBy,
        Instant createdAt,
        Instant updatedAt
) {
}
