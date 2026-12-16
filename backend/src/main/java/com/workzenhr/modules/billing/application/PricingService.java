package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;

import java.util.List;

/**
 * Pure pricing maths — port of {@code calculators/pricing-core.ts} plus the
 * throwing variant in {@code services/pricing.server.ts}
 * ({@code requireMonthlyPrice}). Integer paise only; {@code FIXED_PER_SEAT}
 * and {@code GRADUATED_TIERS} models; included seats are free; seats beyond
 * {@code maxSeats} fail with {@code SEAT_LIMIT}.
 *
 * <p>NOTE: this is a pure-math port — no DB, no HTTP. The impl must be a
 * stateless calculator (see MODULE.md).
 */
public interface PricingService {

    /** Explicit rupees -&gt; paise (never reinterprets an integer). Throws {@link BusinessException} on negative/non-finite input. */
    int rupeesToPaise(double rupees);

    /** Paise -&gt; rupees. Throws {@link BusinessException} on negative/non-integer input. */
    double paiseToRupees(int paise);

    /** Validation errors for a plan pricing config; empty list = valid. */
    List<String> validatePlanPricing(PlanPricingDTO pricing);

    int billableSeats(int activeEmployees, int includedSeats);

    PriceOutcomeDTO monthlyPrice(PlanPricingDTO pricing, int activeEmployees);

    PriceOutcomeDTO yearlyPrice(PlanPricingDTO pricing, int activeEmployees);

    /**
     * Throwing route-handler variant ({@code requireMonthlyPrice}): returns
     * the amount in paise or throws {@link BusinessException} mapping the
     * TS outcomes SEAT_LIMIT / INVALID_PRICING_CONFIG.
     */
    int requireMonthlyPrice(PlanPricingDTO pricing, int activeEmployees);
}
