package com.workzenhr.modules.billing.calculators;

import com.workzenhr.modules.billing.domain.Plan;

/**
 * Pricing facts shared by billing adapters and services. A plan is free only
 * when every canonical and legacy price field is zero (or unset): a plan with
 * any charge is never treated as free.
 */
public final class PlanPricingFacts {

    private PlanPricingFacts() {
        throw new AssertionError("utility class");
    }

    public static boolean isFree(Plan plan) {
        return plan != null
                && plan.getPerSeatMonthlyPaise() <= 0
                && plan.getPerSeatYearlyPaise() <= 0
                && plan.getPriceMonthly() <= 0
                && plan.getPriceYearly() <= 0;
    }
}
