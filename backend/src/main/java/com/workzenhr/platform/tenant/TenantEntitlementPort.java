package com.workzenhr.platform.tenant;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Billing entitlement contract used during tenant provisioning and tenant
 * detail projections. Lives in the tenant foundation so platformadmin never
 * imports the billing business module (ArchUnit). Adapter lives in billing
 * infrastructure.
 */
public interface TenantEntitlementPort {

    /** Subscription facts for one tenant (null plan fields when plan row missing). */
    record Entitlement(String subscriptionId, String planId, String planName, String planKey,
                       String status, String billingCycle, Integer seats,
                       Instant startedAt, Instant trialEndsAt, Instant currentPeriodEnd,
                       Instant cancelledAt) {
    }

    /**
     * Creates the initial subscription for a freshly provisioned tenant from
     * {@code planKey}. Returns empty only when the tenant already has a
     * subscription (idempotent replay); implementations throw a business
     * exception when the plan key is unknown/inactive.
     */
    Optional<Entitlement> provisionTrial(String tenantId, String planKey, Instant now);

    /** Current entitlement of a tenant, empty when no subscription exists. */
    Optional<Entitlement> findByTenantId(String tenantId);

    /** Seat limit of the tenant's subscription, empty when uncapped/absent. */
    Optional<Integer> seatLimit(String tenantId);

    /**
     * Module keys the tenant's plan entitles (always-on modules included).
     * Used by the tenant session payload so the workspace navigation can gate
     * feature items on the real plan instead of guessing. Empty when the
     * tenant has no subscription/plan.
     */
    default List<String> planModules(String tenantId) {
        return List.of();
    }

    /** Plan-gated module key for a tenant API path, or empty for always-on/unknown paths. */
    default Optional<String> gatedModuleFromPath(String pathname) {
        return Optional.empty();
    }

    /**
     * Authoritative server-side check for a gated module. Implementations must
     * fail closed for missing subscriptions, expired trials/periods, unknown
     * statuses, missing plans, and modules absent from the effective snapshot.
     */
    default boolean isModuleEntitled(String tenantId, String moduleKey, Instant now) {
        return false;
    }
}
