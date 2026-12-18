package com.workzenhr.modules.notifications.webhook.application;

import java.util.List;

/**
 * Webhook outbox contract (V12 foundation slice, notifications-owned).
 *
 * <p>Zoho parity target (gap analysis X1/Y16): tenant-configured receivers for
 * domain events, with durable delivery state and bounded retries. HTTP
 * management lives in {@code notifications.api.WebhookController} (gated on
 * {@code notifications:manage_webhooks}); business modules emit events
 * through the foundation {@code WebhookOutboxPort} instead of this service.
 *
 * <p>Every method is tenant-scoped at the service layer (in addition to RLS):
 * a subscription or delivery belonging to another tenant is indistinguishable
 * from a missing one (404), never readable or mutable cross-tenant.
 */
public interface WebhookService {

    /**
     * Creates an active subscription with a server-generated signing secret.
     * The secret is returned only here, exactly once.
     */
    WebhookSubscriptionCreated createSubscription(String tenantId, String createdBy,
                                                  CreateWebhookSubscriptionRequest request);

    /** Tenant-scoped list, newest first. Never includes signing secrets. */
    List<WebhookSubscriptionView> listSubscriptions(String tenantId);

    /**
     * Disables a subscription (idempotent): it stops receiving new enqueues,
     * and any still-PENDING deliveries for it fail terminally on their next
     * delivery pass instead of being sent.
     */
    WebhookSubscriptionView disableSubscription(String tenantId, String subscriptionId);

    /**
     * Recent deliveries for one subscription of this tenant, newest first,
     * bounded by {@code limit} (non-positive = service default). A
     * subscription belonging to another tenant (or missing) is a 404, never
     * an empty list. Views carry delivery health only — never the payload.
     */
    List<WebhookDeliveryView> listDeliveries(String tenantId, String subscriptionId, int limit);

    /**
     * Outbox enqueue: creates one PENDING delivery row per ACTIVE subscription
     * of this tenant matching {@code eventType}. Returns how many rows were
     * created (0 when nobody subscribed — not an error).
     */
    int enqueue(String tenantId, String eventType, String payload);

    /**
     * Attempts up to {@code limit} due PENDING deliveries for one tenant
     * (oldest {@code nextAttemptAt} first), recording success/failure,
     * bounded attempts and exponential backoff on each row. Each row is
     * atomically claimed before the HTTP call, so overlapping runs or
     * multiple nodes never double-deliver the same row. Callable
     * synchronously by the worker handler; see the impl for semantics.
     */
    WebhookDeliverResult deliverPending(String tenantId, int limit);

    /**
     * Dead-letter recovery: re-queues one terminally FAILED delivery of this
     * tenant (and of the given subscription) for another bounded attempt
     * round. The attempt budget is reset; the previous error/response status
     * stay visible as evidence until the next attempt overwrites them.
     * Foreign-tenant, foreign-subscription and missing ids are all 404;
     * PENDING/SUCCEEDED rows or an inactive subscription are 409.
     */
    WebhookDeliveryView retryDelivery(String tenantId, String subscriptionId, String deliveryId);

    /**
     * Delivery-outbox health for one tenant: counts per state plus the oldest
     * due row's age signal (for backlog alerting). Tenant-scoped read only.
     */
    WebhookDeliveryHealth health(String tenantId);
}
