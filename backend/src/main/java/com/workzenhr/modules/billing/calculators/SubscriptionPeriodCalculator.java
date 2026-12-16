package com.workzenhr.modules.billing.calculators;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * Pure renewal period maths — port of the period logic inside TS
 * {@code services/subscription-renew.service.server.ts} ({@code addMonths}
 * plus the anchor selection): an already-expired period renews from today,
 * not from the stale end date; a live period stacks the next cycle onto its
 * current end. Month arithmetic clamps month-end overflow (Jan 31 + 1 month
 * -&gt; Feb 28/29, never Mar 3), exactly like the TS clamp.
 *
 * <p>TS {@code Date} arithmetic uses the server-local timezone; this port
 * uses UTC (documented deviation — the TS deployment timezone is not
 * recorded anywhere in the source).
 *
 * <p>Extracted as a pure function because {@code renewSubscription} itself
 * is fail-closed ({@code PAYMENTS_NOT_CONFIGURED}) until a verified gateway
 * path exists; when that lands, the renewal transaction calls
 * {@link #nextPeriodEnd} with the re-read subscription row.
 */
public final class SubscriptionPeriodCalculator {

    private SubscriptionPeriodCalculator() {
        throw new AssertionError("utility class");
    }

    /** Months added per renewal cycle (TS: YEARLY -&gt; 12, otherwise 1). */
    public static int renewalMonths(String billingCycle) {
        return "YEARLY".equals(billingCycle) ? 12 : 1;
    }

    /**
     * Anchor the next period extends from: the current period end when it is
     * still in the future, otherwise {@code now} (TS:
     * {@code base = fresh.currentPeriodEnd > now ? fresh.currentPeriodEnd : now}).
     * A null period end degrades to {@code now}.
     */
    public static Instant periodBase(Instant currentPeriodEnd, Instant now) {
        Instant effectiveNow = now != null ? now : Instant.now();
        if (currentPeriodEnd != null && currentPeriodEnd.isAfter(effectiveNow)) {
            return currentPeriodEnd;
        }
        return effectiveNow;
    }

    /** Add months with month-end clamping (TS {@code addMonths}). */
    public static Instant addMonthsClamped(Instant base, int months) {
        ZonedDateTime zoned = base.atZone(ZoneOffset.UTC);
        // java.time plusMonths already clamps the day-of-month to the last
        // valid day of the target month — the same result as the TS
        // setMonth + setDate(0) clamp.
        return zoned.plusMonths(months).toInstant();
    }

    /** Next period end after one renewal cycle anchored at {@link #periodBase}. */
    public static Instant nextPeriodEnd(Instant currentPeriodEnd, String billingCycle, Instant now) {
        return addMonthsClamped(periodBase(currentPeriodEnd, now), renewalMonths(billingCycle));
    }
}
