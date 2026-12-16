package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/**
 * Port of the TS {@code computePayslip} input object in
 * {@code payroll-engine-core.ts}. {@code components == null} selects legacy
 * mode; an empty list is component mode with zero earnings (the distinction
 * is load-bearing — TS checks {@code components !== undefined}).
 * {@code payableDays}/{@code periodMonth}/{@code pfExempt} are nullable
 * (TS optional). {@code config} is expected to be a normalised
 * {@link PayrollRuleConfig} (see {@code PayrollEngineConfig.normalizeRuleConfig}).
 */
public record ComputePayslipInput(
        SalaryInput salary,
        PayrollRuleConfig config,
        int workingDays,
        BigDecimal paidDays,
        BigDecimal payableDays,
        BigDecimal otherDeductions,
        YtdContext ytd,
        Integer periodMonth,
        Boolean pfExempt,
        List<PayrollComponentLine> components,
        TaxProfileInput taxProfile) {

    public ComputePayslipInput {
        components = components == null ? null : List.copyOf(components);
    }

    /** Minimal legacy-mode input (no optional fields). */
    public static ComputePayslipInput of(SalaryInput salary, PayrollRuleConfig config, int workingDays, int paidDays) {
        return of(salary, config, workingDays, BigDecimal.valueOf(paidDays));
    }

    /** Fractional paid-days input (Wave AD: half-day LOP gives 0.5 fractions). */
    public static ComputePayslipInput of(SalaryInput salary, PayrollRuleConfig config, int workingDays, BigDecimal paidDays) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays,
                null, null, null, null, null, null, null);
    }

    public ComputePayslipInput withPayableDays(BigDecimal v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, v, otherDeductions, ytd, periodMonth, pfExempt, components, taxProfile);
    }

    public ComputePayslipInput withOtherDeductions(BigDecimal v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, payableDays, v, ytd, periodMonth, pfExempt, components, taxProfile);
    }

    public ComputePayslipInput withYtd(YtdContext v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, payableDays, otherDeductions, v, periodMonth, pfExempt, components, taxProfile);
    }

    public ComputePayslipInput withPeriodMonth(Integer v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, payableDays, otherDeductions, ytd, v, pfExempt, components, taxProfile);
    }

    public ComputePayslipInput withPfExempt(Boolean v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, payableDays, otherDeductions, ytd, periodMonth, v, components, taxProfile);
    }

    public ComputePayslipInput withComponents(List<PayrollComponentLine> v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, payableDays, otherDeductions, ytd, periodMonth, pfExempt, v, taxProfile);
    }

    public ComputePayslipInput withTaxProfile(TaxProfileInput v) {
        return new ComputePayslipInput(salary, config, workingDays, paidDays, payableDays, otherDeductions, ytd, periodMonth, pfExempt, components, v);
    }
}
