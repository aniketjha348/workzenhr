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

    /**
     * True when {@code planKey} names an existing, active plan that carries no
     * charge at all (both canonical per-seat paise rates and both legacy rupee
     * prices are zero or less). Unknown/inactive keys are false, never free.
     *
     * <p>Used by self-serve signup: a public signup may only provision the free
     * plan; paid plans are purchased later from the tenant Billing surface.
     */
    default boolean isFreePlan(String planKey) {
        return false;
    }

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
}
