package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code PayrollComponentLine} in {@code types.ts}: one evaluated
 * salary-component line for a {@code computePayslip} call. {@code amount} is the
 * FULL-MONTH evaluated amount (the engine prorates it exactly like the legacy
 * buckets). {@code category} is the SalaryComponentCategory domain
 * (EARNING | DEDUCTION | EMPLOYER_CONTRIBUTION | BENEFIT | REIMBURSEMENT | INFO);
 * only EARNING lines feed gross. Field names/flags align with
 * {@code SalaryComponentResponse} in the application layer.
 */
public record PayrollComponentLine(
        String key,
        String category,
        BigDecimal amount,
        boolean isTaxable,
        boolean inPfWage,
        boolean inEsiWage,
        boolean inBonusWage) {

    /** Convenience factory for an EARNING line (the common test/template case). */
    public static PayrollComponentLine earning(String key, BigDecimal amount,
                                               boolean inPfWage, boolean inEsiWage, boolean inBonusWage) {
        return new PayrollComponentLine(key, "EARNING", amount, true, inPfWage, inEsiWage, inBonusWage);
    }
}
