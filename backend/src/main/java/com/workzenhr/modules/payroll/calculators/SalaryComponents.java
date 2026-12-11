package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Port of {@code salary-components.ts} (inventory P1 #24): salary-component
 * registry mathematics — formula evaluation and wage-base sums. Pure and
 * IO-free, as in TS.
 *
 * <p>The TS kind domain is exactly {@code FIXED | PERCENT_OF_BASIC |
 * PERCENT_OF_GROSS} ({@code SalaryComponentKind}); there are no
 * variable/one-time kinds in the registry — frequency/one-time handling is
 * not invented here (master prompt §3.8H: never invent rates or rules).
 * Wave AC extends the domain for template evaluation only with
 * {@code PERCENT_OF_CTC}, {@code BALANCE_OF_CTC} (the remainder-of-CTC
 * line) and {@code FORMULA} (a safe-DSL expression, see
 * {@link PayrollFormula}); {@link #evaluateComponentAmount} has no running
 * sum or expression context, so the last two evaluate to 0 there and are
 * only honoured by the sequential
 * {@link #componentLinesFromTemplate(List, SalaryInput, BigDecimal)}.
 * Percent bounds (0..100) are a validator concern in TS and are likewise
 * NOT enforced here; this pure function just computes, with the engine's
 * non-negative clamp (TS comment on {@code evaluateComponentAmount}).</p>
 *
 * <p><b>Rounding:</b> TS {@code round2 = Math.round((n + EPSILON) * 100) / 100}
 * (paise, half-up) — the {@code roundMoney} of {@code loan.ts}, deliberately
 * different from the engine's whole-rupee {@code round}. Delegates to
 * {@link ChapterVIACalculator#round2(BigDecimal)} (HALF_UP to 2 places on exact
 * decimal input, which reproduces the TS oracle .005-boundary cases
 * 1.005→1.01 / 2.675→2.68). {@code null} is the Java analogue of TS
 * non-finite and clamps to 0 via {@link PayrollEngineShared#nonNeg(BigDecimal)}.</p>
 *
 * <p><b>Wage-base semantics</b> (TS header, verified against the engine):
 * PF wage = basic only, uncapped; ESI wage = gross when at/under threshold
 * (the gate stays engine-level; {@code inEsiWage} here only says "counts
 * toward gross"); bonus wage = basic + other allowances (HRA/variable
 * excluded); every bucket feeds annualised gross for TDS with the HRA
 * exemption computed engine-side. {@link #wageBasesForComponents} is the
 * unconditional flag sum — eligibility gates remain in
 * {@link PayrollEngineEarnings}/{@link PayrollEngineCore}.</p>
 *
 * <p>Also ports the two separable pure evaluators of
 * {@code payroll-run-computation-components.server.ts}
 * ({@link #componentLinesFromTemplate}, {@link #defaultComponentLinesForSalary}).
 * TODO (service layer, not ported): that file's
 * {@code loadDefaultTemplateLines} bulk-loads the tenant default template
 * from the DB (IO) — deliberately left to the payroll service wave.</p>
 */
public final class SalaryComponents {

    /** TS {@code SalaryComponentKind} literal: fixed amount. */
    public static final String KIND_FIXED = "FIXED";
    /** TS {@code SalaryComponentKind} literal: percent of the basic basis. */
    public static final String KIND_PERCENT_OF_BASIC = "PERCENT_OF_BASIC";
    /** TS {@code SalaryComponentKind} literal: percent of the gross basis. */
    public static final String KIND_PERCENT_OF_GROSS = "PERCENT_OF_GROSS";
    /** Wave AC kind: percent of the monthly CTC basis. */
    public static final String KIND_PERCENT_OF_CTC = "PERCENT_OF_CTC";
    /** Wave AC kind: remainder of CTC after the earnings evaluated so far. */
    public static final String KIND_BALANCE_OF_CTC = "BALANCE_OF_CTC";
    /** Wave AC kind: safe formula-DSL expression stored on the template line. */
    public static final String KIND_FORMULA = "FORMULA";

    /**
     * TS {@code DEFAULT_SALARY_COMPONENTS}, transcribed exactly (flags and
     * sort orders). These reproduce the legacy 4 buckets so component mode
     * pays identically; all four are FIXED today and EARNING/taxable.
     */
    public static final List<SalaryComponentDefinition> DEFAULT_SALARY_COMPONENTS = List.of(
            new SalaryComponentDefinition("BASIC", "Basic", "EARNING",
                    true, true, true, true, KIND_FIXED, 10),
            new SalaryComponentDefinition("HRA", "HRA", "EARNING",
                    true, false, true, false, KIND_FIXED, 20),
            new SalaryComponentDefinition("OTHER_ALLOWANCES", "Other allowances", "EARNING",
                    true, false, true, true, KIND_FIXED, 30),
            new SalaryComponentDefinition("VARIABLE_PAY", "Variable pay", "EARNING",
                    true, false, true, false, KIND_FIXED, 40));

    private SalaryComponents() {
    }

    /** TS {@code round2}: paise rounding (see class javadoc). */
    public static BigDecimal round2(BigDecimal value) {
        return ChapterVIACalculator.round2(value);
    }

    /**
     * TS {@code evaluateComponentAmount(kind, value, basis)}:
     * FIXED → value; PERCENT_OF_BASIC → value% × basis.basic;
     * PERCENT_OF_GROSS → value% × basis.gross; any other kind → 0 (TS switch
     * default). Value and bases are non-neg-clamped first; the result is
     * round2. A {@code null} basis is treated as zero bases (Java guard —
     * TS FIXED never reads the basis, so FIXED is unaffected; the percent
     * branches would throw in TS on a missing basis object).
     */
    public static BigDecimal evaluateComponentAmount(String kind, BigDecimal value,
                                                     SalaryComponentBasis basis) {
        BigDecimal v = PayrollEngineShared.nonNeg(value);
        if (kind == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        switch (kind) {
            case KIND_FIXED:
                return round2(v);
            case KIND_PERCENT_OF_BASIC:
                return round2(v.divide(BigDecimal.valueOf(100), MathContext.DECIMAL128)
                        .multiply(PayrollEngineShared.nonNeg(basis == null ? null : basis.basic())));
            case KIND_PERCENT_OF_GROSS:
                return round2(v.divide(BigDecimal.valueOf(100), MathContext.DECIMAL128)
                        .multiply(PayrollEngineShared.nonNeg(basis == null ? null : basis.gross())));
            case KIND_PERCENT_OF_CTC:
                // CTC basis absent (the two-arg TS shape) reads as 0, exactly
                // like the TS switch default for this formerly-unknown kind.
                return round2(v.divide(BigDecimal.valueOf(100), MathContext.DECIMAL128)
                        .multiply(PayrollEngineShared.nonNeg(basis == null ? null : basis.ctc())));
            case KIND_BALANCE_OF_CTC:
            case KIND_FORMULA:
                // No running-sum / expression context in this standalone
                // evaluator: both kinds are honoured only by the sequential
                // template evaluator below, and read as 0 here (documented).
                return BigDecimal.ZERO.setScale(2);
            default:
                return BigDecimal.ZERO.setScale(2);
        }
    }

    /**
     * TS {@code wageBasesForComponents(lines)}: unconditional flag sums of
     * non-neg-clamped amounts, each total round2. A {@code null} list yields
     * all zeros and {@code null} lines are skipped (Java guards; TS would
     * throw iterating a missing/non-object line).
     */
    public static WageBases wageBasesForComponents(List<WageBaseLine> lines) {
        BigDecimal pfWage = BigDecimal.ZERO;
        BigDecimal esiWage = BigDecimal.ZERO;
        BigDecimal bonusWage = BigDecimal.ZERO;
        if (lines != null) {
            for (WageBaseLine line : lines) {
                if (line == null) {
                    continue;
                }
                BigDecimal amount = PayrollEngineShared.nonNeg(line.amount());
                if (line.inPfWage()) {
                    pfWage = pfWage.add(amount);
                }
                if (line.inEsiWage()) {
                    esiWage = esiWage.add(amount);
                }
                if (line.inBonusWage()) {
                    bonusWage = bonusWage.add(amount);
                }
            }
        }
        return new WageBases(round2(pfWage), round2(esiWage), round2(bonusWage));
    }

    /**
     * Same flag sums over already-evaluated {@link PayrollComponentLine}s
     * (P0 engine input). Convenience adapter over
     * {@link #wageBasesForComponents(List)}; a separate overweight method
     * name is required because Java cannot overload on the generic element
     * type alone.
     */
    public static WageBases wageBasesForPayrollComponentLines(List<PayrollComponentLine> lines) {
        if (lines == null) {
            return wageBasesForComponents(null);
        }
        List<WageBaseLine> adapted = new ArrayList<>(lines.size());
        for (PayrollComponentLine line : lines) {
            adapted.add(line == null ? null
                    : new WageBaseLine(line.amount(), line.inPfWage(), line.inEsiWage(), line.inBonusWage()));
        }
        return wageBasesForComponents(adapted);
    }

    /**
     * Legacy 4-bucket gross of a structure (TS service helper
     * {@code legacyGrossOf}): basic+hra+other+variable, raw sums (the
     * evaluator clamps). Null fields count as 0 (Java guard).
     */
    private static BigDecimal legacyGrossOf(SalaryInput salary) {
        SalaryInput s = salary == null ? SalaryInput.zero() : salary;
        return PayrollEngineShared.orZero(s.basicMonthly())
                .add(PayrollEngineShared.orZero(s.hraMonthly()))
                .add(PayrollEngineShared.orZero(s.otherAllowancesMonthly()))
                .add(PayrollEngineShared.orZero(s.variablePayMonthly()));
    }

    /**
     * Port of the pure evaluator {@code componentLinesFromTemplate} in
     * {@code payroll-run-computation-components.server.ts}: evaluates every
     * template line against the structure bases (basic = basicMonthly,
     * gross = legacy 4-bucket gross — the documented v1 bases, not a
     * recursive component sum). Unknown kinds evaluate to 0. A {@code null}
     * list yields an empty list and {@code null} lines are skipped (Java
     * guards); a {@code null} salary is treated as all-zero.
     */
    public static List<PayrollComponentLine> componentLinesFromTemplate(
            List<TemplateComponentLineLike> lines, SalaryInput salary) {
        // No explicit CTC on the structure: the legacy four-bucket gross is
        // the documented CTC fallback basis, so PERCENT_OF_CTC then behaves
        // exactly like PERCENT_OF_GROSS instead of silently zeroing.
        return componentLinesFromTemplate(lines, salary, null);
    }

    /**
     * Wave AC sequential template evaluator. Lines are evaluated in order;
     * {@code RUNNING} (and the {@code BALANCE_OF_CTC} remainder) is the sum
     * of the EARNING amounts already evaluated in this template - deductions
     * and other categories never reduce it. {@code ctcMonthly} is the
     * structure's explicit monthly CTC, or null to fall back to the legacy
     * four-bucket gross as the CTC basis (documented). {@code FORMULA} lines
     * evaluate their stored DSL expression with {@link PayrollFormula}; a
     * malformed expression throws {@link IllegalArgumentException} so the
     * service can fail the compute loudly (400) instead of paying a wrong
     * amount. {@code BALANCE_OF_CTC} ignores {@code value} and pays
     * {@code max(0, ctc - running)}. All other kinds defer to
     * {@link #evaluateComponentAmount(String, BigDecimal, SalaryComponentBasis)}
     * (unknown kinds evaluate to 0, TS parity).
     */
    public static List<PayrollComponentLine> componentLinesFromTemplate(
            List<TemplateComponentLineLike> lines, SalaryInput salary, BigDecimal ctcMonthly) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        SalaryInput s = salary == null ? SalaryInput.zero() : salary;
        BigDecimal legacyGross = legacyGrossOf(s);
        BigDecimal ctc = ctcMonthly == null ? legacyGross : PayrollEngineShared.nonNeg(ctcMonthly);
        SalaryComponentBasis basis = new SalaryComponentBasis(s.basicMonthly(), legacyGross, ctc);
        BigDecimal basicBasis = PayrollEngineShared.nonNeg(s.basicMonthly());
        List<PayrollComponentLine> out = new ArrayList<>(lines.size());
        BigDecimal running = BigDecimal.ZERO;
        // Wave AD: amounts of lines evaluated so far, keyed by upper-case
        // component key, so later FORMULA lines may reference earlier lines
        // (e.g. HRA_BASIC). Self/future references are absent by
        // construction and fail loudly in the DSL.
        Map<String, BigDecimal> evaluatedByKey = new HashMap<>();
        for (TemplateComponentLineLike l : lines) {
            if (l == null) {
                continue;
            }
            BigDecimal amount = evaluateTemplateLine(l, basis, basicBasis, legacyGross, ctc, running, evaluatedByKey);
            out.add(new PayrollComponentLine(l.key(), l.category(), amount,
                    l.isTaxable(), l.inPfWage(), l.inEsiWage(), l.inBonusWage()));
            if (l.key() != null) {
                evaluatedByKey.put(l.key().trim().toUpperCase(java.util.Locale.ROOT), amount);
            }
            if ("EARNING".equals(l.category())) {
                running = running.add(amount);
            }
        }
        return List.copyOf(out);
    }

    private static BigDecimal evaluateTemplateLine(TemplateComponentLineLike line,
                                                     SalaryComponentBasis basis,
                                                     BigDecimal basicBasis, BigDecimal grossBasis,
                                                     BigDecimal ctc, BigDecimal running,
                                                     Map<String, BigDecimal> evaluatedByKey) {
        String kind = line.kind();
        if (KIND_FORMULA.equals(kind)) {
            BigDecimal evaluated = PayrollFormula.evaluate(line.formula(),
                    new PayrollFormula.Context(basicBasis, PayrollEngineShared.nonNeg(grossBasis),
                            ctc, running, evaluatedByKey));
            return round2(PayrollEngineShared.nonNeg(evaluated));
        }
        if (KIND_BALANCE_OF_CTC.equals(kind)) {
            return round2(PayrollEngineShared.maxZero(ctc.subtract(running)));
        }
        return evaluateComponentAmount(kind, line.value(), basis);
    }

    /**
     * Port of the pure evaluator {@code defaultComponentLinesForSalary} in
     * {@code payroll-run-computation-components.server.ts}: synthesises the
     * default registry buckets from a structure (BASIC/HRA/OTHER_ALLOWANCES/
     * VARIABLE_PAY amounts by key, evaluated with each definition's
     * {@code defaultKind}) so the component-mode engine reproduces the
     * legacy 4-bucket payslip by construction. A {@code null} salary is
     * treated as all-zero (Java guard).
     */
    public static List<PayrollComponentLine> defaultComponentLinesForSalary(SalaryInput salary) {
        SalaryInput s = salary == null ? SalaryInput.zero() : salary;
        Map<String, BigDecimal> amountByKey = new HashMap<>();
        amountByKey.put("BASIC", s.basicMonthly());
        amountByKey.put("HRA", s.hraMonthly());
        amountByKey.put("OTHER_ALLOWANCES", s.otherAllowancesMonthly());
        amountByKey.put("VARIABLE_PAY", s.variablePayMonthly());
        SalaryComponentBasis basis = new SalaryComponentBasis(s.basicMonthly(), legacyGrossOf(s));
        List<PayrollComponentLine> out = new ArrayList<>(DEFAULT_SALARY_COMPONENTS.size());
        for (SalaryComponentDefinition def : DEFAULT_SALARY_COMPONENTS) {
            BigDecimal amount = amountByKey.getOrDefault(def.key(), BigDecimal.ZERO);
            out.add(new PayrollComponentLine(def.key(), def.category(),
                    evaluateComponentAmount(def.defaultKind(), amount, basis),
                    def.isTaxable(), def.inPfWage(), def.inEsiWage(), def.inBonusWage()));
        }
        return List.copyOf(out);
    }
}
