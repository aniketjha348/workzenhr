package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.application.WebhookService;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import org.springframework.stereotype.Component;

/**
 * Notifications-owned adapter for {@link WebhookOutboxPort}: delegates to
 * {@link WebhookService#enqueue}, so subscription fan-out, tenant scoping
 * and event/payload validation stay in the one webhook service.
 *
 * <p>No {@code @Transactional} here and no exception swallowing: the
 * service's {@code enqueue} is transactional and joins the producer's
 * transaction, and its validation (blank tenant/event/payload, malformed
 * event name) deliberately propagates so a malformed event rolls the
 * producer change back instead of being silently lost — see the port
 * javadoc. A valid event with no subscribers creates zero rows (no-op).
 */
@Component
public class WebhookOutboxPortAdapter implements WebhookOutboxPort {

    private final WebhookService webhookService;

    public WebhookOutboxPortAdapter(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @Override
    public void enqueue(String tenantId, String eventType, String payloadJson) {
        webhookService.enqueue(tenantId, eventType, payloadJson);
    }
}
