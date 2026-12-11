package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/**
 * Port of {@code payroll-engine-earnings.ts}: earnings bases in legacy
 * 4-bucket mode and salary-component mode.
 *
 * <p><b>Rounding:</b> every prorated amount uses whole-rupee
 * {@link PayrollEngineShared#round(BigDecimal)} (TS {@code round}), applied per
 * line/bucket exactly as TS — sums are of already-rounded values. The
 * full-month bonus wage ({@code bonusWageFull}) is NOT rounded here (TS adds
 * unprorated {@code nonNeg} amounts); the core rounds once after applying the
 * ratio, rate and cap.</p>
 *
 * <p><b>FBP route (Wave S1, verified):</b> {@code REIMBURSEMENT} lines are a
 * no-op here by design (TS parity, pinned by {@code PayrollComponentModeTest}).
 * Flexible Benefit REIMBURSEMENT heads are therefore <b>not</b> widened
 * engine-wide; the run assembler re-categorises FBP reimbursement heads as
 * {@code EARNING} lines (amount = {@code FbpCalculator.effectiveMonthly})
 * before handing lines to the engine, so they are paid inside gross while
 * non-FBP reimbursement template lines keep their historical no-op.</p>
 */
public final class PayrollEngineEarnings {

    /** TS {@code computeEarningsBases} return shape. */
    public record EarningsBases(
            BigDecimal basic,
            BigDecimal hra,
            BigDecimal allowances,
            BigDecimal variablePay,
            BigDecimal gross,
            BigDecimal pfBase,
            BigDecimal esiBase,
            BigDecimal bonusWageFull,
            BigDecimal basicFull,
            BigDecimal componentDeductions,
            BigDecimal employerContributions) {
    }

    private PayrollEngineEarnings() {
    }

    /**
     * TS {@code computeEarningsBases({ salary, components? }, ratio)}.
     * {@code components == null} selects legacy mode (TS {@code components !== undefined});
     * an empty list is component mode with zero earnings — the distinction matters.
     * A {@code null} salary (or null component fields) is treated as 0; TS would
     * throw on a missing salary object, so this is a documented Java-side guard.
     */
    public static EarningsBases computeEarningsBases(SalaryInput salary,
                                                     List<PayrollComponentLine> components,
                                                     BigDecimal ratio) {
        BigDecimal r = ratio == null ? BigDecimal.ZERO : ratio;
        BigDecimal basic = BigDecimal.ZERO;
        BigDecimal hra = BigDecimal.ZERO;
        BigDecimal allowances = BigDecimal.ZERO;
        BigDecimal variablePay = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal pfBase = BigDecimal.ZERO;
        BigDecimal esiBase = BigDecimal.ZERO;
        BigDecimal bonusWageFull = BigDecimal.ZERO;
        BigDecimal basicFull = BigDecimal.ZERO;
        BigDecimal componentDeductions = BigDecimal.ZERO;
        BigDecimal employerContributions = BigDecimal.ZERO;

        if (components != null) {
            // Component mode: every aggregate derives from the evaluated lines,
            // each prorated by the SAME ratio and whole-rupee rounding as legacy.
            for (PayrollComponentLine line : components) {
                if (line == null) {
                    continue;
                }
                BigDecimal full = PayrollEngineShared.nonNeg(line.amount());
                BigDecimal prorated = PayrollEngineShared.round(full.multiply(r));
                if (line.inPfWage()) {
                    pfBase = pfBase.add(prorated);
                }
                if (line.inEsiWage()) {
                    esiBase = esiBase.add(prorated);
                }
                if (line.inBonusWage()) {
                    bonusWageFull = bonusWageFull.add(full);
                }
                String key = line.key() == null ? "" : line.key().toUpperCase();
                switch (key) {
                    case "BASIC" -> {
                        basic = basic.add(prorated);
                        basicFull = basicFull.add(full);
                    }
                    case "HRA" -> hra = hra.add(prorated);
                    case "OTHER_ALLOWANCES" -> allowances = allowances.add(prorated);
                    case "VARIABLE_PAY" -> variablePay = variablePay.add(prorated);
                    default -> {
                        // No bucket mapping (TS default branch).
                    }
                }
                if ("EARNING".equals(line.category())) {
                    gross = gross.add(prorated);
                } else if ("DEDUCTION".equals(line.category())) {
                    componentDeductions = componentDeductions.add(prorated);
                } else if ("EMPLOYER_CONTRIBUTION".equals(line.category())) {
                    employerContributions = employerContributions.add(prorated);
                }
                // BENEFIT / REIMBURSEMENT / INFO (and unknown): no v1 effect.
            }
        } else {
            SalaryInput s = salary == null ? SalaryInput.zero() : salary;
            basic = PayrollEngineShared.round(PayrollEngineShared.nonNeg(s.basicMonthly()).multiply(r));
            hra = PayrollEngineShared.round(PayrollEngineShared.nonNeg(s.hraMonthly()).multiply(r));
            allowances = PayrollEngineShared.round(PayrollEngineShared.nonNeg(s.otherAllowancesMonthly()).multiply(r));
            variablePay = PayrollEngineShared.round(PayrollEngineShared.nonNeg(s.variablePayMonthly()).multiply(r));
            gross = basic.add(hra).add(allowances).add(variablePay);
            pfBase = basic;
            esiBase = gross;
            bonusWageFull = PayrollEngineShared.nonNeg(s.basicMonthly())
                    .add(PayrollEngineShared.nonNeg(s.otherAllowancesMonthly()));
            basicFull = PayrollEngineShared.nonNeg(s.basicMonthly());
        }
        return new EarningsBases(basic, hra, allowances, variablePay, gross, pfBase, esiBase,
                bonusWageFull, basicFull, componentDeductions, employerContributions);
    }
}
