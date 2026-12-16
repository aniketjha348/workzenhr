package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One past period of a salary-revision arrears computation: the
 * previously-finalised payslip for that period plus everything needed to
 * recompute that same period under the revised salary structure, exactly as
 * {@code PayrollRunServiceImpl.computeRun} built the original input
 * (normalised config, resolved working days, paid days, tax profile, YTD,
 * period month, PF-exempt flag, evaluated template lines). The calculator
 * never mutates these values and never rewrites {@code finalizedPayslip}:
 * history stays immutable, the delta is carried into the payout month.
 *
 * <p><b>Revised-side shapes (in precedence order, mirroring computeRun):</b>
 * a non-empty {@code revisedTemplateLines} is evaluated through
 * {@link SalaryComponents#componentLinesFromTemplate(List, SalaryInput, BigDecimal)}
 * with {@code revisedCtcMonthly} as the CTC basis; otherwise a non-null
 * {@code revisedComponentLines} is used as the already-evaluated component
 * lines (an empty list stays component mode with zero earnings, exactly as
 * the engine treats it); otherwise legacy four-bucket mode. An empty
 * template-line list therefore means legacy mode, matching computeRun's
 * "empty resolution = legacy" rule.</p>
 *
 * <p><b>Baseline other deductions:</b> the past run's {@code otherDeductions}
 * input (e.g. loan recovery actually taken that month) is not re-derived
 * from scratch: when {@code finalizedComponentLines} (the immutable
 * calculation snapshot's full-month lines) are supplied, the calculator
 * derives it as {@code finalized.otherDeductions - prorated old component
 * deductions} so loan/other amounts cancel in the delta and component
 * deductions are never double-counted. An explicit
 * {@code baselineOtherDeductions} overrides that derivation. In legacy mode
 * (no component lines on either side) the baseline is simply
 * {@code finalized.otherDeductions}.</p>
 *
 * <p><b>Context honesty:</b> {@code config}, {@code ytd} and
 * {@code taxProfile} must be the values <em>as at the past period</em>
 * (the rule version that produced the finalised payslip, normalised for
 * that period's financial year; YTD from paid payslips before that period).
 * Passing the payout month's current config/YTD instead would attribute
 * rule changes to the salary revision. The calculator cannot detect that
 * misuse; the service layer owns this reconstruction.</p>
 *
 * <p>List fields are defensively copied (null stays null, preserving the
 * legacy/component distinction); {@code periodMonth} is validated 1..12.
 * Deeper validation (non-null finalized/salary/config, day ranges) is
 * {@link ArrearsCalculator}'s job, failing loudly with
 * {@link IllegalArgumentException}.</p>
 */
public record ArrearsPeriodInput(
        int periodYear,
        int periodMonth,
        LocalDate revisedEffectiveFrom,
        PayslipComputation finalizedPayslip,
        List<PayrollComponentLine> finalizedComponentLines,
        SalaryInput revisedSalary,
        List<TemplateComponentLineLike> revisedTemplateLines,
        List<PayrollComponentLine> revisedComponentLines,
        BigDecimal revisedCtcMonthly,
        PayrollRuleConfig config,
        int workingDays,
        BigDecimal paidDays,
        BigDecimal payableDays,
        BigDecimal baselineOtherDeductions,
        YtdContext ytd,
        TaxProfileInput taxProfile,
        Boolean pfExempt) {

    public ArrearsPeriodInput {
        if (periodMonth < 1 || periodMonth > 12) {
            throw new IllegalArgumentException("periodMonth must be 1..12 but was " + periodMonth + ".");
        }
        finalizedComponentLines = finalizedComponentLines == null ? null : List.copyOf(finalizedComponentLines);
        revisedTemplateLines = revisedTemplateLines == null ? null : List.copyOf(revisedTemplateLines);
        revisedComponentLines = revisedComponentLines == null ? null : List.copyOf(revisedComponentLines);
    }

    /** Legacy four-bucket revision (no template on either side). */
    public static ArrearsPeriodInput legacy(int periodYear, int periodMonth, LocalDate revisedEffectiveFrom,
                                            PayslipComputation finalizedPayslip, SalaryInput revisedSalary,
                                            PayrollRuleConfig config, int workingDays, BigDecimal paidDays) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip, null,
                revisedSalary, null, null, null, config, workingDays, paidDays, null, null, null, null, null);
    }

    /**
     * Template revision: {@code revisedTemplateLines} are evaluated by the
     * calculator (reuse of {@link SalaryComponents}), mirroring computeRun's
     * template branch. {@code finalizedComponentLines} is the past payslip's
     * calculation snapshot (null only when the past run was legacy mode and
     * {@code baselineOtherDeductions} is supplied via {@link #withBaselineOtherDeductions}).
     */
    public static ArrearsPeriodInput templated(int periodYear, int periodMonth, LocalDate revisedEffectiveFrom,
                                               PayslipComputation finalizedPayslip,
                                               List<PayrollComponentLine> finalizedComponentLines,
                                               SalaryInput revisedSalary,
                                               List<TemplateComponentLineLike> revisedTemplateLines,
                                               BigDecimal revisedCtcMonthly,
                                               PayrollRuleConfig config, int workingDays, BigDecimal paidDays) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, revisedTemplateLines, null, revisedCtcMonthly,
                config, workingDays, paidDays, null, null, null, null, null);
    }

    /** Pre-evaluated revised component lines (the caller already ran the template evaluator, as computeRun does). */
    public static ArrearsPeriodInput withEvaluatedComponents(int periodYear, int periodMonth,
                                                             LocalDate revisedEffectiveFrom,
                                                             PayslipComputation finalizedPayslip,
                                                             List<PayrollComponentLine> finalizedComponentLines,
                                                             SalaryInput revisedSalary,
                                                             List<PayrollComponentLine> revisedComponentLines,
                                                             PayrollRuleConfig config, int workingDays,
                                                             BigDecimal paidDays) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, null, revisedComponentLines, null,
                config, workingDays, paidDays, null, null, null, null, null);
    }

    public ArrearsPeriodInput withPayableDays(BigDecimal v) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, revisedTemplateLines, revisedComponentLines,
                revisedCtcMonthly, config, workingDays, paidDays, v, baselineOtherDeductions, ytd, taxProfile, pfExempt);
    }

    public ArrearsPeriodInput withBaselineOtherDeductions(BigDecimal v) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, revisedTemplateLines, revisedComponentLines,
                revisedCtcMonthly, config, workingDays, paidDays, payableDays, v, ytd, taxProfile, pfExempt);
    }

    public ArrearsPeriodInput withYtd(YtdContext v) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, revisedTemplateLines, revisedComponentLines,
                revisedCtcMonthly, config, workingDays, paidDays, payableDays, baselineOtherDeductions, v, taxProfile, pfExempt);
    }

    public ArrearsPeriodInput withTaxProfile(TaxProfileInput v) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, revisedTemplateLines, revisedComponentLines,
                revisedCtcMonthly, config, workingDays, paidDays, payableDays, baselineOtherDeductions, ytd, v, pfExempt);
    }

    public ArrearsPeriodInput withPfExempt(Boolean v) {
        return new ArrearsPeriodInput(periodYear, periodMonth, revisedEffectiveFrom, finalizedPayslip,
                finalizedComponentLines, revisedSalary, revisedTemplateLines, revisedComponentLines,
                revisedCtcMonthly, config, workingDays, paidDays, payableDays, baselineOtherDeductions, ytd, taxProfile, v);
    }
}
