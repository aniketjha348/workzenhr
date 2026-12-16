package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.domain.Subscription;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Spring Data port of {@code repositories/subscription.repository.server.ts}.
 * Tenant-name search stitching from the TS service needs the tenant module
 * (see MODULE.md cross-module TODOs); here only billing-owned filters exist.
 */
public interface SubscriptionRepository extends JpaRepository<Subscription, String> {

    Optional<Subscription> findByTenantId(String tenantId);

    Page<Subscription> findAllByStatus(String status, Pageable pageable);

    Page<Subscription> findAllByTenantIdIn(Iterable<String> tenantIds, Pageable pageable);

    Page<Subscription> findAllByStatusAndTenantIdIn(String status, Iterable<String> tenantIds, Pageable pageable);
}
