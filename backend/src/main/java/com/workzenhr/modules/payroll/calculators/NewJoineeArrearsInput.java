package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * New-joinee arrears input (Zoho model): the employee joined after that
 * month's regular run was already processed, so the days worked since
 * joining in the missed month were never paid. The arrears are the missed
 * month computed as if the employee had been in that run — identical
 * proration to the engine ({@code paidDays/workingDays}, whole-rupee per
 * line) with {@code payableDays = paidDays} by default, so days before
 * joining are never LOP (engine {@code payableDays} semantics).
 *
 * <p>The caller counts {@code paidDays} (working days actually worked
 * since the date of joining, fractional for half-days, net of any LOP
 * since joining) under the same divisor rules computeRun applies
 * (run divisor mode, per-employee {@code divisorWorkingDays} override) —
 * the calculator deliberately does not convert calendar days to working
 * days, because ACTUAL/FIXED divisors and holiday calendars live in the
 * service layer. {@code payableDays} may be supplied when LOP since
 * joining must surface as LOP (then {@code payableDays >= paidDays}):
 * working days from joining to month-end.</p>
 *
 * <p>Revised-side shapes mirror {@link ArrearsPeriodInput}: non-empty
 * {@code templateLines} are evaluated via {@link SalaryComponents};
 * otherwise non-null {@code evaluatedComponents} are used as-is; otherwise
 * legacy buckets. {@code otherDeductions} defaults to 0 through the null
 * mapping (a missed first month normally has no loan recovery in it).</p>
 */
public record NewJoineeArrearsInput(
        String employeeId,
        int periodYear,
        int periodMonth,
        LocalDate joiningDate,
        SalaryInput salary,
        List<TemplateComponentLineLike> templateLines,
        List<PayrollComponentLine> evaluatedComponents,
        BigDecimal ctcMonthly,
        PayrollRuleConfig config,
        int workingDays,
        BigDecimal paidDays,
        BigDecimal payableDays,
        BigDecimal otherDeductions,
        YtdContext ytd,
        TaxProfileInput taxProfile,
        Boolean pfExempt) {

    public NewJoineeArrearsInput {
        if (periodMonth < 1 || periodMonth > 12) {
            throw new IllegalArgumentException("periodMonth must be 1..12 but was " + periodMonth + ".");
        }
        templateLines = templateLines == null ? null : List.copyOf(templateLines);
        evaluatedComponents = evaluatedComponents == null ? null : List.copyOf(evaluatedComponents);
    }

    /** Legacy four-bucket joiner salary. */
    public static NewJoineeArrearsInput legacy(String employeeId, int periodYear, int periodMonth,
                                               LocalDate joiningDate, SalaryInput salary,
                                               PayrollRuleConfig config, int workingDays, BigDecimal paidDays) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                null, null, null, config, workingDays, paidDays, null, null, null, null, null);
    }

    /** Joiner paid from a salary template evaluated by the calculator (computeRun template branch). */
    public static NewJoineeArrearsInput templated(String employeeId, int periodYear, int periodMonth,
                                                  LocalDate joiningDate, SalaryInput salary,
                                                  List<TemplateComponentLineLike> templateLines,
                                                  BigDecimal ctcMonthly,
                                                  PayrollRuleConfig config, int workingDays, BigDecimal paidDays) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                templateLines, null, ctcMonthly, config, workingDays, paidDays, null, null, null, null, null);
    }

    public NewJoineeArrearsInput withPayableDays(BigDecimal v) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                templateLines, evaluatedComponents, ctcMonthly, config, workingDays, paidDays, v,
                otherDeductions, ytd, taxProfile, pfExempt);
    }

    public NewJoineeArrearsInput withOtherDeductions(BigDecimal v) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                templateLines, evaluatedComponents, ctcMonthly, config, workingDays, paidDays, payableDays,
                v, ytd, taxProfile, pfExempt);
    }

    public NewJoineeArrearsInput withYtd(YtdContext v) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                templateLines, evaluatedComponents, ctcMonthly, config, workingDays, paidDays, payableDays,
                otherDeductions, v, taxProfile, pfExempt);
    }

    public NewJoineeArrearsInput withTaxProfile(TaxProfileInput v) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                templateLines, evaluatedComponents, ctcMonthly, config, workingDays, paidDays, payableDays,
                otherDeductions, ytd, v, pfExempt);
    }

    public NewJoineeArrearsInput withPfExempt(Boolean v) {
        return new NewJoineeArrearsInput(employeeId, periodYear, periodMonth, joiningDate, salary,
                templateLines, evaluatedComponents, ctcMonthly, config, workingDays, paidDays, payableDays,
                otherDeductions, ytd, taxProfile, v);
    }
}
