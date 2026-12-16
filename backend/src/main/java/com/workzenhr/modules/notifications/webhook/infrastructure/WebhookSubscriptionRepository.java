package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.domain.WebhookSubscription;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookSubscriptionRepository extends JpaRepository<WebhookSubscription, String> {

    List<WebhookSubscription> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    /** Tenant-scoped lookup: a foreign tenant's subscription id resolves to empty. */
    Optional<WebhookSubscription> findByIdAndTenantId(String id, String tenantId);

    /** Fan-out source for {@code enqueue}: every active subscription for one event type. */
    List<WebhookSubscription> findByTenantIdAndEventTypeAndActiveTrue(String tenantId, String eventType);
}
