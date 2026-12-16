package com.workzenhr.modules.billing.calculators;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.billing.domain.Subscription;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Renewal period maths from TS
 * {@code services/subscription-renew.service.server.ts}: the anchor is the
 * current period end while it is still live (periods stack), otherwise
 * today; month addition clamps month-end overflow (Jan 31 -&gt; Feb 28).
 * (The renew operation itself is gateway-gated 503 — see
 * {@code SubscriptionServiceImpl}; this pure calculator is the logic the
 * future gateway transaction will call.)
 */
class SubscriptionPeriodCalculatorTest {

    private static Subscription fixture(String billingCycle, Instant currentPeriodEnd) {
        Subscription sub = new Subscription();
        sub.setBillingCycle(billingCycle);
        sub.setCurrentPeriodEnd(currentPeriodEnd);
        return sub;
    }

    @Test
    void livePeriodStacksOntoCurrentEndMonthly() {
        Subscription sub = fixture("MONTHLY", Instant.parse("2026-07-15T04:00:00Z"));
        Instant now = Instant.parse("2026-06-15T04:00:00Z");

        Instant next = SubscriptionPeriodCalculator.nextPeriodEnd(
                sub.getCurrentPeriodEnd(), sub.getBillingCycle(), now);

        assertThat(next).isEqualTo(Instant.parse("2026-08-15T04:00:00Z"));
    }

    @Test
    void expiredPeriodRenewsFromTodayNotStaleEnd() {
        Subscription sub = fixture("MONTHLY", Instant.parse("2026-01-15T04:00:00Z"));
        Instant now = Instant.parse("2026-06-15T04:00:00Z");

        Instant next = SubscriptionPeriodCalculator.nextPeriodEnd(
                sub.getCurrentPeriodEnd(), sub.getBillingCycle(), now);

        assertThat(next).isEqualTo(Instant.parse("2026-07-15T04:00:00Z"));
    }

    @Test
    void yearlyCycleAddsTwelveMonths() {
        Subscription sub = fixture("YEARLY", Instant.parse("2027-06-15T04:00:00Z"));
        Instant now = Instant.parse("2026-06-15T04:00:00Z");

        Instant next = SubscriptionPeriodCalculator.nextPeriodEnd(
                sub.getCurrentPeriodEnd(), sub.getBillingCycle(), now);

        assertThat(next).isEqualTo(Instant.parse("2028-06-15T04:00:00Z"));
    }

    @Test
    void monthEndClampsInsteadOfOverflowing() {
        // Jan 31 + 1 month -> Feb 28 (2026 is not a leap year), never Mar 3.
        Instant next = SubscriptionPeriodCalculator.addMonthsClamped(
                Instant.parse("2026-01-31T04:00:00Z"), 1);

        assertThat(next).isEqualTo(Instant.parse("2026-02-28T04:00:00Z"));
    }

    @Test
    void nullPeriodEndAnchorsAtNow() {
        Instant now = Instant.parse("2026-06-15T04:00:00Z");

        assertThat(SubscriptionPeriodCalculator.periodBase(null, now)).isEqualTo(now);
        assertThat(SubscriptionPeriodCalculator.renewalMonths("YEARLY")).isEqualTo(12);
        assertThat(SubscriptionPeriodCalculator.renewalMonths("MONTHLY")).isEqualTo(1);
        assertThat(SubscriptionPeriodCalculator.renewalMonths(null)).isEqualTo(1);
    }
}
