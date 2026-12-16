package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code ComputeTdsInput} in {@code payroll-engine-tds.ts}.
 * {@code ytd} / {@code taxProfile} are nullable (TS optional).
 *
 * <p>Wave S1 additive: {@code fbpExemptAnnual} carries the annualised FBP
 * REIMBURSEMENT exemption (threaded from {@link TaxProfileInput} by
 * {@link PayrollEngineCore}) so {@link PayrollEngineTds} can subtract it
 * beside the HRA exemption. Null/negative reads as {@code ZERO}; the
 * seven-arg compatibility constructor keeps every pre-S1 call identical.</p>
 */
public record ComputeTdsInput(
        PayrollRuleConfig config,
        BigDecimal gross,
        BigDecimal basic,
        BigDecimal hra,
        BigDecimal professionalTax,
        YtdContext ytd,
        TaxProfileInput taxProfile,
        BigDecimal fbpExemptAnnual) {

    public ComputeTdsInput {
        fbpExemptAnnual = PayrollEngineShared.maxZero(PayrollEngineShared.orZero(fbpExemptAnnual));
    }

    /** Pre-S1 seven-arg shape: no FBP exemption (defaults to ZERO). */
    public ComputeTdsInput(PayrollRuleConfig config, BigDecimal gross, BigDecimal basic,
                           BigDecimal hra, BigDecimal professionalTax, YtdContext ytd,
                           TaxProfileInput taxProfile) {
        this(config, gross, basic, hra, professionalTax, ytd, taxProfile, BigDecimal.ZERO);
    }
}
