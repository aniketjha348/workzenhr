package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/**
 * Barrel/facade port of {@code payroll-engine.ts} (the TS entry point
 * re-exporting config/shared/tax/earnings/TDS/core/summary). Java callers may
 * use this facade or the split classes directly; both delegate to the same
 * implementations. TS barrel exports only {@code applyRebate}/{@code applySurcharge}
 * from the tax file — {@code progressiveTax}/{@code ptFor} remain on
 * {@link PayrollEngineTax} only, as in TS.
 *
 * <p>PORTED CONFIG DATA warning applies to {@link #DEFAULT_PAYROLL_RULE_CONFIG}:
 * see {@link PayrollEngineConfig} (master prompt §3.8H).</p>
 */
public final class PayrollEngine {

    /** TS {@code DEFAULT_PAYROLL_RULE_CONFIG} (same instance as on {@link PayrollEngineConfig}). */
    public static final PayrollRuleConfig DEFAULT_PAYROLL_RULE_CONFIG =
            PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    /** TS {@code EDLI_RATE} (via {@code payroll-engine-shared.ts}). */
    public static final BigDecimal EDLI_RATE = PayrollEngineShared.EDLI_RATE;

    private PayrollEngine() {
    }

    /** TS {@code normalizeRuleConfig(config)}. */
    public static PayrollRuleConfig normalizeRuleConfig(PayrollRuleConfig config) {
        return PayrollEngineConfig.normalizeRuleConfig(config);
    }

    /** TS {@code normalizeRuleConfig(config, financialYear)}. */
    public static PayrollRuleConfig normalizeRuleConfig(PayrollRuleConfig config, String financialYear) {
        return PayrollEngineConfig.normalizeRuleConfig(config, financialYear);
    }

    /** TS {@code applyRebate(...)} — see {@link PayrollEngineTax}. */
    public static PayrollEngineTax.RebateResult applyRebate(BigDecimal taxable, BigDecimal tax,
                                                           BigDecimal limitAnnual, BigDecimal maxRebate,
                                                           boolean marginalRelief, BigDecimal excludedIncome) {
        return PayrollEngineTax.applyRebate(taxable, tax, limitAnnual, maxRebate, marginalRelief, excludedIncome);
    }

    /** TS {@code applySurcharge(...)} — see {@link PayrollEngineTax}. */
    public static PayrollEngineTax.SurchargeResult applySurcharge(BigDecimal taxable, BigDecimal baseTax,
                                                                  List<TaxSlab> slabs, List<TaxSlab> surchargeSlabs,
                                                                  boolean marginalRelief) {
        return PayrollEngineTax.applySurcharge(taxable, baseTax, slabs, surchargeSlabs, marginalRelief);
    }

    /** TS {@code computePayslip(input)}. */
    public static PayslipComputation computePayslip(ComputePayslipInput input) {
        return PayrollEngineCore.computePayslip(input);
    }

    /** TS {@code summarizePayslips(payslips)}. */
    public static PayrollEngineSummary.PayslipSummary summarizePayslips(List<PayslipComputation> payslips) {
        return PayrollEngineSummary.summarizePayslips(payslips);
    }

    /** TS {@code workingDaysForMonth(year, month, holidays, weeklyOffDays?)}. */
    public static int workingDaysForMonth(int year, int month, List<String> holidays, List<Integer> weeklyOffDays) {
        return PayrollEngineSummary.workingDaysForMonth(year, month, holidays, weeklyOffDays);
    }

    public static int workingDaysForMonth(int year, int month, List<String> holidays) {
        return PayrollEngineSummary.workingDaysForMonth(year, month, holidays);
    }
}
