package com.workzenhr.modules.notifications.webhook.application;

import java.time.Instant;

/**
 * Delivery-outbox health for one tenant: current counts per state plus the
 * age signal operators alert on.
 *
 * @param pending             rows waiting for an attempt (including retries)
 * @param due                 pending rows that are due right now
 * @param succeeded           rows delivered successfully
 * @param failed              terminally failed rows (dead-letter; recoverable
 *                            through {@link WebhookService#retryDelivery})
 * @param oldestDueCreatedAt  creation time of the oldest due row, or null
 *                            when nothing is due
 */
public record WebhookDeliveryHealth(
        long pending,
        long due,
        long succeeded,
        long failed,
        Instant oldestDueCreatedAt) {
}
