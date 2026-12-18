package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.domain.DeliveryStatus;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Claims one due webhook delivery for this worker before any HTTP call.
 *
 * <p>The claim is a single conditional UPDATE on the outbox row (see
 * {@link WebhookDeliveryRepository#claim}), executed in its own
 * {@code REQUIRES_NEW} transaction so it is <b>committed before</b> the
 * delivery attempt: a concurrent worker in the same or another node then sees
 * the lease and skips the row instead of double-POSTing it. The lease is
 * {@link #DEFAULT_LEASE}; if this worker crashes mid-attempt the row becomes
 * due again after the lease expires (at-least-once delivery, receivers dedupe
 * on the delivery id).
 *
 * <p>Deliberately no schema change: the lease reuses the existing
 * {@code next_attempt_at} column and its {@code (tenant_id, status,
 * next_attempt_at)} index.
 */
@Component
public class WebhookDeliveryClaimer {

    /** How long a claimed row stays invisible to other workers. */
    static final Duration DEFAULT_LEASE = Duration.ofMinutes(5);

    private final WebhookDeliveryRepository deliveryRepository;

    public WebhookDeliveryClaimer(WebhookDeliveryRepository deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    /**
     * Returns true when this caller may attempt the delivery, false when the
     * row is missing, not PENDING, no longer due, or already claimed.
     * Claim parameters are validated so a null id/tenant never reaches SQL.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claim(String tenantId, String deliveryId, Instant now) {
        if (tenantId == null || tenantId.isBlank()
                || deliveryId == null || deliveryId.isBlank() || now == null) {
            return false;
        }
        return deliveryRepository.claim(deliveryId, tenantId, DeliveryStatus.PENDING,
                now, now.plus(DEFAULT_LEASE)) == 1;
    }
}
