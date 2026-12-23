package com.workzenhr.modules.billing.calculators;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Proration credit: full before a period starts, half at midpoint, zero after. */
class BillingProrationCalculatorTest {

    private static final Instant NOW = Instant.parse("2026-12-23T00:00:00Z");

    @Test
    void fullCycleRemainingCreditsTheWholePrice() {
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                149_000, NOW.plusSeconds(30 * 86_400), NOW, "MONTHLY"))
                .isEqualTo(149_000);
    }

    @Test
    void halfPeriodCreditsHalfRoundedUp() {
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                149_000, NOW.plusSeconds(15 * 86_400), NOW, "MONTHLY"))
                .isEqualTo(74_500);
    }

    @Test
    void expiredPeriodCreditsNothing() {
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                149_000, NOW.minusSeconds(1), NOW, "MONTHLY"))
                .isZero();
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                149_000, NOW, NOW, "MONTHLY"))
                .isZero();
    }

    @Test
    void freePlanAndMissingPeriodCreditNothing() {
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                0, NOW.plusSeconds(86_400), NOW, "MONTHLY")).isZero();
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                149_000, null, NOW, "MONTHLY")).isZero();
    }

    @Test
    void yearlyCycleUsesThe365DayLength() {
        // Half of a 365-day year, expressed as the remaining duration.
        long halfYearSeconds = (365L * 86_400) / 2;
        assertThat(BillingProrationCalculator.remainingCreditPaise(
                1_490_000, NOW.plusSeconds(halfYearSeconds), NOW, "YEARLY"))
                .isEqualTo(745_000);
    }
}
