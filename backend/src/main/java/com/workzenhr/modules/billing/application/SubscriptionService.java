package com.workzenhr.modules.billing.application;

/**
 * Subscription operations — port of {@code services/subscription.service.server.ts}
 * and its split siblings ({@code subscription-query}, {@code -patch},
 * {@code -renew}, {@code -snapshot}).
 *
 * <p>Rules the impl must keep: tenant-name search stitching and
 * deleted-tenant guards need the tenant/platform contract (TODO in
 * MODULE.md); plan change creates an atomic MIGRATION snapshot; seat-cap
 * guard against the governing snapshot; renew bills snapshot terms, uses an
 * invoice advisory lock, and fails closed in production
 * ({@code PAYMENTS_NOT_CONFIGURED}) until a verified gateway path exists;
 * REPRICE is the only way existing subscriptions adopt new plan terms.
 */
public interface SubscriptionService {

    SubscriptionListResponseDTO listSubscriptions(SubscriptionListQueryDTO query);

    SubscriptionDTO patchSubscription(String id, SubscriptionPatchRequest request);

    RenewSubscriptionResultDTO renewSubscription(String id);

    RepriceResultDTO repriceSubscription(String id);

    SnapshotListResponseDTO listSnapshots(String id);
}
