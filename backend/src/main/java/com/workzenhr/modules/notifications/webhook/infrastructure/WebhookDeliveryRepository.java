package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.domain.DeliveryStatus;
import com.workzenhr.modules.notifications.webhook.domain.WebhookDelivery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, String> {

    Optional<WebhookDelivery> findByIdAndTenantId(String id, String tenantId);

    /** Recent deliveries for one subscription of one tenant, newest first. */
    List<WebhookDelivery> findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(
            String tenantId, String subscriptionId, Pageable pageable);

    /**
     * Oldest due rows for one tenant (PENDING with no schedule yet, or
     * {@code nextAttemptAt} reached), bounded by the caller's page size so one
     * delivery pass stays finite.
     */
    @Query("select d from WebhookDelivery d where d.tenantId = :tenantId and d.status = :status "
            + "and (d.nextAttemptAt is null or d.nextAttemptAt <= :now) "
            + "order by d.nextAttemptAt asc, d.createdAt asc")
    List<WebhookDelivery> findDue(@Param("tenantId") String tenantId,
                                  @Param("status") DeliveryStatus status,
                                  @Param("now") Instant now,
                                  Pageable pageable);
}
