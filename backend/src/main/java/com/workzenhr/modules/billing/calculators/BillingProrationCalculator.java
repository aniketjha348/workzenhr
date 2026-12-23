package com.workzenhr.modules.billing.calculators;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Proration credit for an in-cycle plan/seat change. The remaining value of
 * the current cycle is {@code currentCyclePrice * remaining / cycleLength},
 * rounded half-up to whole paise and clamped to the invoice price.
 *
 * <p>The cycle length is a documented approximation (30 days monthly,
 * 365 days yearly) because subscriptions store only the period end, not the
 * period start. The credit is zero when nothing was paid (free plan), when
 * the period already ended, or when the period is unknown.
 */
public final class BillingProrationCalculator {

    private static final long MONTHLY_CYCLE_DAYS = 30;
    private static final long YEARLY_CYCLE_DAYS = 365;

    private BillingProrationCalculator() {
        throw new AssertionError("utility class");
    }

    public static long remainingCreditPaise(long currentCyclePricePaise,
                                            Instant periodEnd,
                                            Instant now,
                                            String billingCycle) {
        if (currentCyclePricePaise <= 0 || periodEnd == null) {
            return 0;
        }
        Instant effectiveNow = now != null ? now : Instant.now();
        if (!periodEnd.isAfter(effectiveNow)) {
            return 0;
        }
        long cycleDays = "YEARLY".equals(billingCycle) ? YEARLY_CYCLE_DAYS : MONTHLY_CYCLE_DAYS;
        long cycleMillis = Duration.ofDays(cycleDays).toMillis();
        long remainingMillis = Duration.between(effectiveNow, periodEnd).toMillis();
        if (remainingMillis >= cycleMillis) {
            return currentCyclePricePaise;
        }
        BigDecimal credit = BigDecimal.valueOf(currentCyclePricePaise)
                .multiply(BigDecimal.valueOf(remainingMillis))
                .divide(BigDecimal.valueOf(cycleMillis), 0, RoundingMode.HALF_UP);
        long value = credit.longValue();
        return Math.max(0, Math.min(currentCyclePricePaise, value));
    }
}
