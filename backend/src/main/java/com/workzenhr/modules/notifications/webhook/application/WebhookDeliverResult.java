package com.workzenhr.modules.notifications.webhook.application;

/**
 * Outcome of one {@code deliverPending} pass for one tenant.
 *
 * @param attempted      due rows considered in this pass
 * @param succeeded      rows delivered (2xx) in this pass
 * @param retryScheduled rows failed but still PENDING with a backoff time
 * @param failed         rows moved to terminal FAILED in this pass (attempt
 *                       budget exhausted, or subscription inactive/missing at
 *                       delivery time)
 */
public record WebhookDeliverResult(int attempted, int succeeded, int retryScheduled, int failed) {
}
