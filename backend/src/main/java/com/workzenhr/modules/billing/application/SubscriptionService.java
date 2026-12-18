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

    /**
     * Prices a renewal server-side from the plan row and the subscription's
     * seats/cycle, creates a real gateway order and records a PENDING invoice
     * row keyed by the order id. Fail-closed 503 when the gateway is not
     * configured; CANCELLED subscriptions are 409.
     */
    RenewalOrderDTO createRenewalOrder(String id);

    /**
     * Confirms a renewal checkout: verifies the Razorpay signature for the
     * order, re-reads the payment from the gateway (captured + exact amount),
     * then settles the PENDING invoice exactly once (unique payment id) and
     * extends the subscription period in the same transaction.
     */
    RenewSubscriptionResultDTO confirmRenewal(String id, ConfirmRenewalRequest request);

    /**
     * Settlement shared with the Razorpay webhook: marks the PENDING invoice
     * for {@code orderId} PAID with {@code paymentId} at most once and extends
     * the subscription period. Returns true when the payment is (already)
     * settled, false when the order is unknown/ignored.
     */
    boolean settleVerifiedRenewal(String orderId, String paymentId, long amountPaise);

    /**
     * Records a failed gateway payment for a renewal order (webhook
     * {@code payment.failed}): the PENDING invoice becomes FAILED with a
     * reason, so operators retry by creating a fresh order. Idempotent.
     */
    boolean markRenewalPaymentFailed(String orderId, String reason);

    RepriceResultDTO repriceSubscription(String id);

    SnapshotListResponseDTO listSnapshots(String id);
}
