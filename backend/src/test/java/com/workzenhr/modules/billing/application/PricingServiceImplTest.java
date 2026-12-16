package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.common.BusinessException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Oracle: {@code D:/hrms/tests/unit/pricing.test.ts} against TS
 * {@code calculators/pricing-core.ts} — cases ported one-to-one.
 */
class PricingServiceImplTest {

    private final PricingServiceImpl pricing = new PricingServiceImpl();

    private static PlanPricingDTO fixed() {
        return new PlanPricingDTO("FIXED_PER_SEAT", 14_900, 149_000, 0, 500, "CUSTOM", List.of());
    }

    private static PlanPricingDTO with(PlanPricingDTO base, String model, int monthly, int yearly,
                                       int included, int max, String annual, List<PricingTierDTO> tiers) {
        return new PlanPricingDTO(
                model != null ? model : base.pricingModel(),
                monthly,
                yearly,
                included,
                max,
                annual != null ? annual : base.annualPolicy(),
                tiers != null ? tiers : base.tiers());
    }

    private int amount(PlanPricingDTO plan, int seats) {
        PriceOutcomeDTO outcome = pricing.monthlyPrice(plan, seats);
        if (!outcome.ok()) {
            throw new AssertionError(outcome.message());
        }
        return outcome.amountPaise();
    }

    @Test
    void currencyConversion() {
        assertThat(pricing.rupeesToPaise(149)).isEqualTo(14_900);
        assertThat(pricing.rupeesToPaise(0)).isEqualTo(0);
        assertThat(pricing.rupeesToPaise(0.1)).isEqualTo(10);
        assertThat(pricing.paiseToRupees(14_900)).isEqualTo(149.0);
        assertThatThrownBy(() -> pricing.rupeesToPaise(-1)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> pricing.rupeesToPaise(Double.NaN)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> pricing.paiseToRupees(-100)).isInstanceOf(BusinessException.class);
        // TS paiseToRupees(14950.5) throws on non-integer input; the Java
        // int signature cannot express a fractional paise value.
    }

    @Test
    void starterFreePlan() {
        PlanPricingDTO starter = new PlanPricingDTO(
                "FIXED_PER_SEAT", 0, 0, 10, 10, "TWELVE_MONTHS", List.of());
        assertThat(amount(starter, 1)).isZero();
        assertThat(amount(starter, 10)).isZero();

        PriceOutcomeDTO eleventh = pricing.monthlyPrice(starter, 11);
        assertThat(eleventh.ok()).isFalse();
        assertThat(eleventh.code()).isEqualTo("SEAT_LIMIT");
    }

    @Test
    void professionalPerSeat() {
        PlanPricingDTO professional = fixed();
        for (int seats : new int[] {100, 150, 250, 300, 400, 500}) {
            assertThat(amount(professional, seats)).isEqualTo(seats * 14_900);
        }
        PriceOutcomeDTO at500 = pricing.monthlyPrice(professional, 500);
        assertThat(at500.ok()).isTrue();
        assertThat(at500.effectivePerSeatPaise()).isEqualTo(14_900);
        assertThat(pricing.monthlyPrice(professional, 501).ok()).isFalse();
        assertThat(pricing.billableSeats(10, 10)).isZero();
        assertThat(pricing.billableSeats(150, 10)).isEqualTo(140);
    }

    @Test
    void businessConfigurableMax() {
        PlanPricingDTO business = with(fixed(), null, 24_900, 249_000, 0, 500, null, null);
        assertThat(amount(business, 500)).isEqualTo(500 * 24_900);
        assertThat(pricing.monthlyPrice(business, 501).ok()).isFalse();

        PlanPricingDTO raised = with(fixed(), null, 24_900, 149_000, 0, 700, null, null);
        assertThat(amount(raised, 600)).isEqualTo(600 * 24_900);
    }

    @Test
    void annualPolicies() {
        PlanPricingDTO base = fixed();
        PlanPricingDTO twelve = with(base, null, base.perSeatMonthlyPaise(), base.perSeatYearlyPaise(),
                0, 500, "TWELVE_MONTHS", null);
        assertThat(pricing.yearlyPrice(twelve, 100).amountPaise()).isEqualTo(amount(base, 100) * 12);

        PlanPricingDTO twoFree = with(base, null, base.perSeatMonthlyPaise(), base.perSeatYearlyPaise(),
                0, 500, "TWO_MONTHS_FREE", null);
        assertThat(pricing.yearlyPrice(twoFree, 100).amountPaise()).isEqualTo(amount(base, 100) * 10);

        PlanPricingDTO custom = with(base, null, base.perSeatMonthlyPaise(), 149_000, 0, 500, "CUSTOM", null);
        assertThat(pricing.yearlyPrice(custom, 100).amountPaise()).isEqualTo(100 * 149_000);

        PlanPricingDTO customNoYearly = with(base, null, base.perSeatMonthlyPaise(), 0, 0, 500, "CUSTOM", null);
        assertThat(pricing.validatePlanPricing(customNoYearly)).isNotEmpty();
    }

    @Test
    void graduatedTiers() {
        PlanPricingDTO graduated = with(fixed(), "GRADUATED_TIERS", 14_900, 149_000, 0, 500, "CUSTOM", List.of(
                new PricingTierDTO(1, 10, 10_000),
                new PricingTierDTO(11, 20, 8_000),
                new PricingTierDTO(21, null, 6_000)));
        assertThat(amount(graduated, 15)).isEqualTo(10 * 10_000 + 5 * 8_000);
        assertThat(amount(graduated, 25)).isEqualTo(10 * 10_000 + 10 * 8_000 + 5 * 6_000);

        assertThat(pricing.validatePlanPricing(graduated)).isEmpty();
        PlanPricingDTO empty = with(graduated, null, 14_900, 149_000, 0, 500, null, List.of());
        assertThat(pricing.validatePlanPricing(empty)).isNotEmpty();

        PlanPricingDTO gap = with(graduated, null, 14_900, 149_000, 0, 500, null, List.of(
                new PricingTierDTO(2, 10, 1),
                new PricingTierDTO(11, 20, 1)));
        assertThat(pricing.validatePlanPricing(gap)).isNotEmpty();

        PlanPricingDTO closedTop = with(graduated, null, 14_900, 149_000, 0, 500, null, List.of(
                new PricingTierDTO(1, 10, 1)));
        assertThat(pricing.validatePlanPricing(closedTop)).isNotEmpty();
    }

    @Test
    void invalidConfiguration() {
        assertThat(pricing.validatePlanPricing(
                with(fixed(), null, -1, 149_000, 0, 500, null, null))).isNotEmpty();
        assertThat(pricing.validatePlanPricing(
                with(fixed(), null, 14_900, 149_000, -1, 500, null, null))).isNotEmpty();
        assertThat(pricing.validatePlanPricing(
                with(fixed(), null, 14_900, 149_000, 20, 10, null, null))).isNotEmpty();
        assertThat(pricing.validatePlanPricing(
                with(fixed(), null, 14_900, 149_000, 0, 0, null, null))).isNotEmpty();

        PriceOutcomeDTO seven = pricing.monthlyPrice(fixed(), 7);
        assertThat(seven.ok()).isTrue();
        assertThat(seven.amountPaise()).isEqualTo(7 * 14_900);

        assertThatThrownBy(() -> pricing.billableSeats(10, -1)).isInstanceOf(BusinessException.class);
    }

    @Test
    void failsClosedOnUnsafeAmounts() {
        PlanPricingDTO huge = new PlanPricingDTO(
                "FIXED_PER_SEAT", 100_000_000, 149_000, 0, 1_500_000_000, "CUSTOM", List.of());
        PriceOutcomeDTO monthly = pricing.monthlyPrice(huge, 1_000_000_000);
        assertThat(monthly.ok()).isFalse();
        assertThat(monthly.code()).isEqualTo("INVALID_CONFIG");

        PlanPricingDTO yearlyHuge = new PlanPricingDTO(
                "FIXED_PER_SEAT", 100_000_000, 149_000, 0, 20_000_000, "TWELVE_MONTHS", List.of());
        PriceOutcomeDTO yearly = pricing.yearlyPrice(yearlyHuge, 10_000_000);
        assertThat(yearly.ok()).isFalse();
        assertThat(yearly.code()).isEqualTo("INVALID_CONFIG");
    }

    @Test
    void requireMonthlyPriceMapsOutcomes() {
        assertThat(pricing.requireMonthlyPrice(fixed(), 10)).isEqualTo(10 * 14_900);
        assertThatThrownBy(() -> pricing.requireMonthlyPrice(fixed(), 501))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.errorCode()).isEqualTo("SEAT_LIMIT");
                    assertThat(be.status()).isEqualTo(422);
                });
        PlanPricingDTO invalid = with(fixed(), null, -1, 149_000, 0, 500, null, null);
        assertThatThrownBy(() -> pricing.requireMonthlyPrice(invalid, 10))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo("INVALID_PRICING_CONFIG"));
    }
}
