package com.workzenhr.modules.notifications.webhook.application;

/**
 * One-time create response: the subscription view plus the server-generated
 * signing secret (shown once; the admin must store it receiver-side now).
 * No other read path ever returns the secret.
 */
public record WebhookSubscriptionCreated(WebhookSubscriptionView subscription, String signingSecret) {
}
