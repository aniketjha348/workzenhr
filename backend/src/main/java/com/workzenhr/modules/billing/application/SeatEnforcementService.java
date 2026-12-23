package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;

/**
 * Seat enforcement — port of
 * {@code services/seat-enforcement.server.ts} ({@code remainingSeats},
 * {@code assertSeatAvailable}, {@code assertSeatAvailableInTx}).
 *
 * <p>The TS tx variant takes a Prisma {@code TxClient} and a Postgres
 * advisory lock; in Java the impl must run inside the caller's transaction
 * and take the equivalent per-tenant lock there (the lock mechanism is an
 * impl decision, noted in MODULE.md). Counting non-exited employees needs
 * the employees module — cross-module TODO in MODULE.md; the limit side
 * (subscription + latest snapshot) is billing-owned.
 */
public interface SeatEnforcementService {

    /** Seats left, or {@code null} when no limit is known / no subscription row. */
    Integer remainingSeats(String tenantId);

    /**
     * Effective seat limit for a tenant (purchased seats bounded by the latest
     * snapshot cap, else the plan's employee cap), or {@code null} when
     * unknown. Used by the tenant Billing summary.
     */
    Integer effectiveSeatLimit(String tenantId);

    /** Cheap pre-check. Throws {@link BusinessException} (TS: 403 SEAT_LIMIT) when full. */
    void assertSeatAvailable(String tenantId, int needed);

    /** Authoritative in-transaction variant (TS {@code assertSeatAvailableInTx}). */
    void assertSeatAvailableInTx(String tenantId, int needed);
}
