package com.workzenhr.modules.billing.application;

/**
 * Pure subscription access/seat-limit policy — port of
 * {@code calculators/subscription-policy.ts}
 * ({@code subscriptionAccess}, {@code effectiveSeatLimit};
 * grace window {@code SUBSCRIPTION_GRACE_DAYS = 7}).
 * Pure maths only: the impl must not touch the DB (see MODULE.md).
 */
public interface SubscriptionPolicyService {

    SubscriptionAccessDTO subscriptionAccess(SubscriptionAccessInputDTO input);

    /** Purchased seats bounded by the snapshot/plan hard cap; {@code null} = no known limit. */
    Integer effectiveSeatLimit(EffectiveSeatLimitInputDTO input);
}
