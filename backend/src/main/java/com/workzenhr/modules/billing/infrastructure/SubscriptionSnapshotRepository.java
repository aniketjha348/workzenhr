package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the snapshot queries in {@code repositories/subscription.repository.server.ts}. */
public interface SubscriptionSnapshotRepository extends JpaRepository<SubscriptionSnapshot, String> {

    /** Immutable entitlement history, latest first (TS takes 20). */
    List<SubscriptionSnapshot> findAllBySubscriptionIdOrderByCreatedAtDesc(String subscriptionId);

    Optional<SubscriptionSnapshot> findTopBySubscriptionIdOrderByCreatedAtDesc(String subscriptionId);

    Optional<SubscriptionSnapshot> findTopByTenantIdOrderByCreatedAtDesc(String tenantId);
}
