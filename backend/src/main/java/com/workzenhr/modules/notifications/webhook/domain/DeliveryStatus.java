package com.workzenhr.modules.notifications.webhook.domain;

/**
 * Delivery state machine for one {@link WebhookDelivery} outbox row.
 * {@code PENDING} rows whose {@code nextAttemptAt} has passed are attempted by
 * the delivery worker; a row leaves {@code PENDING} only as {@code SUCCEEDED}
 * (receiver answered 2xx) or {@code FAILED} (attempt budget exhausted, or the
 * subscription was inactive/missing at delivery time — both terminal, no silent
 * retry). Mirrors the {@code status} CHECK constraint in V12.
 */
public enum DeliveryStatus {
    PENDING,
    SUCCEEDED,
    FAILED
}
