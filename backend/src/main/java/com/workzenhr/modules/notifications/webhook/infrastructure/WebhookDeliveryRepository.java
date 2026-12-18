package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.domain.DeliveryStatus;
import com.workzenhr.modules.notifications.webhook.domain.WebhookDelivery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, String> {

    Optional<WebhookDelivery> findByIdAndTenantId(String id, String tenantId);

    /** Recent deliveries for one subscription of one tenant, newest first. */
    List<WebhookDelivery> findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(
            String tenantId, String subscriptionId, Pageable pageable);

    /** Delivery-health counts per state for one tenant (index-backed). */
    long countByTenantIdAndStatus(String tenantId, DeliveryStatus status);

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

    /** Due-row count for one tenant (same predicate as {@link #findDue}). */
    @Query("select count(d) from WebhookDelivery d where d.tenantId = :tenantId and d.status = :status "
            + "and (d.nextAttemptAt is null or d.nextAttemptAt <= :now)")
    long countDue(@Param("tenantId") String tenantId,
                  @Param("status") DeliveryStatus status,
                  @Param("now") Instant now);

    /** Creation time of the oldest due row, for backlog-age alerting (null when none). */
    @Query("select min(d.createdAt) from WebhookDelivery d where d.tenantId = :tenantId "
            + "and d.status = :status and (d.nextAttemptAt is null or d.nextAttemptAt <= :now)")
    Instant oldestDueCreatedAt(@Param("tenantId") String tenantId,
                               @Param("status") DeliveryStatus status,
                               @Param("now") Instant now);

    /**
     * Atomic per-row claim: leases a still-due PENDING row to this worker by
     * moving {@code nextAttemptAt} forward. Returns 1 only for the caller that
     * won the row; every other concurrent worker (same or other node) gets 0
     * and must skip it. A crashed worker's lease expires with the timestamp,
     * so the row becomes due again (at-least-once delivery; receivers dedupe
     * on the delivery id).
     */
    @Modifying
    @Query("update WebhookDelivery d set d.nextAttemptAt = :leaseUntil, d.updatedAt = :now "
            + "where d.id = :id and d.tenantId = :tenantId and d.status = :status "
            + "and (d.nextAttemptAt is null or d.nextAttemptAt <= :now)")
    int claim(@Param("id") String id,
              @Param("tenantId") String tenantId,
              @Param("status") DeliveryStatus status,
              @Param("now") Instant now,
              @Param("leaseUntil") Instant leaseUntil);
}
