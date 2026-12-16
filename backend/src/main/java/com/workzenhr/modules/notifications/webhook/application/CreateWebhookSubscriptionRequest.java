package com.workzenhr.modules.notifications.webhook.application;

/**
 * Create input for a webhook subscription. {@code name} is an optional human
 * label for the receiver; {@code eventType} is a dotted domain event name
 * (e.g. {@code leave.requested}); {@code targetUrl} is validated by the service
 * (https required except loopback http — see the service javadoc).
 */
public record CreateWebhookSubscriptionRequest(String name, String eventType, String targetUrl) {
}
