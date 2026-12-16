package com.workzenhr.platform.tenant;

/**
 * Seat-usage enforcement contract for business modules that create employees
 * without importing the billing module (ArchUnit: business-to-business
 * imports forbidden). Lives in the tenant foundation; the adapter lives in
 * billing infrastructure and delegates to billing's seat enforcement.
 *
 * <p>Semantics (TS {@code seat-enforcement.server.ts}): usage counts
 * non-EXITED, non-deleted employees; the limit comes from the tenant's
 * subscription (purchased seats bounded by the latest snapshot/plan cap).
 * When no limit is known (no subscription row / uncapped plan) the check
 * fails OPEN — a workspace is never locked out by missing billing data,
 * matching TS {@code effectiveSeatLimit} returning null.
 */
public interface TenantSeatUsagePort {

    /**
     * Authoritative in-transaction seat check. Callers should invoke this
     * inside the transaction that creates the employee(s) so the billing
     * adapter can serialize concurrent creates per tenant.
     *
     * @throws com.workzenhr.common.BusinessException with code
     *         {@code SEAT_LIMIT} (403) when {@code used + needed} would exceed
     *         the tenant's effective seat limit
     */
    void assertSeatAvailableInTx(String tenantId, int needed);
}
