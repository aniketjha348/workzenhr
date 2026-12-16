package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Input for {@link ContractorTdsCalculator}: one contractor's monthly gross
 * (the contractor's {@code pay_rate_monthly}), TDS section + optional rate
 * override (fraction, 0.05 = 5%), and the optional EPF/ESI enrolment toggles
 * from the contractor profile (Zoho Y14: EPF/ESI are opt-in per contractor).
 *
 * <p>{@code config} is the tenant's normalised rule pack (rates/thresholds
 * for PF/ESI are preset DATA — see {@code PayrollEngineConfig}); {@code null}
 * means the shipped vendor preset ({@code DEFAULT_PAYROLL_RULE_CONFIG},
 * ceiling ₹25,000). Callers computing a known pay period should pass
 * {@code PayrollEngineConfig.normalizeRuleConfig(pack, periodStart)} so the
 * PF ceiling resolves period-aware exactly as employee runs do.</p>
 */
public record ContractorPayInput(
        BigDecimal monthlyGross,
        ContractorTdsSection tdsSection,
        BigDecimal tdsRateOverride,
        boolean epfEnabled,
        boolean esiEnabled,
        PayrollRuleConfig config) {

    /** Convenience factory against the shipped vendor preset config. */
    public static ContractorPayInput of(BigDecimal monthlyGross, ContractorTdsSection tdsSection,
                                        BigDecimal tdsRateOverride, boolean epfEnabled, boolean esiEnabled) {
        return new ContractorPayInput(monthlyGross, tdsSection, tdsRateOverride, epfEnabled, esiEnabled, null);
    }
}
