package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/** Port of the {@code statutoryBonus} section of {@code PayrollRuleConfig} in {@code types.ts}. */
public record StatutoryBonusConfig(
        Boolean enabled,
        BigDecimal eligibilityWageMonthly,
        BigDecimal calculationWageCapMonthly,
        BigDecimal minRate,
        BigDecimal maxRate) {

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public StatutoryBonusConfig overlayOn(StatutoryBonusConfig base) {
        if (base == null) {
            return this;
        }
        return new StatutoryBonusConfig(
                enabled != null ? enabled : base.enabled,
                eligibilityWageMonthly != null ? eligibilityWageMonthly : base.eligibilityWageMonthly,
                calculationWageCapMonthly != null ? calculationWageCapMonthly : base.calculationWageCapMonthly,
                minRate != null ? minRate : base.minRate,
                maxRate != null ? maxRate : base.maxRate);
    }

    public StatutoryBonusConfig withEnabled(Boolean v) {
        return new StatutoryBonusConfig(v, eligibilityWageMonthly, calculationWageCapMonthly, minRate, maxRate);
    }

    public StatutoryBonusConfig withEligibilityWageMonthly(BigDecimal v) {
        return new StatutoryBonusConfig(enabled, v, calculationWageCapMonthly, minRate, maxRate);
    }

    public StatutoryBonusConfig withCalculationWageCapMonthly(BigDecimal v) {
        return new StatutoryBonusConfig(enabled, eligibilityWageMonthly, v, minRate, maxRate);
    }

    public StatutoryBonusConfig withMinRate(BigDecimal v) {
        return new StatutoryBonusConfig(enabled, eligibilityWageMonthly, calculationWageCapMonthly, v, maxRate);
    }

    public StatutoryBonusConfig withMaxRate(BigDecimal v) {
        return new StatutoryBonusConfig(enabled, eligibilityWageMonthly, calculationWageCapMonthly, minRate, v);
    }
}
