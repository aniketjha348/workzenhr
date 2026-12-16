package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code buildLoanSchedule} input object in {@code loan.ts}.
 * {@code emiOverride} is nullable (TS optional); {@code startMonth} is 1..12.
 */
public record LoanScheduleInput(
        BigDecimal principal,
        BigDecimal annualRatePct,
        int tenureMonths,
        int startYear,
        int startMonth,
        BigDecimal emiOverride) {

    /** Schedule input with a computed EMI (no override). */
    public static LoanScheduleInput of(BigDecimal principal, BigDecimal annualRatePct,
                                       int tenureMonths, int startYear, int startMonth) {
        return new LoanScheduleInput(principal, annualRatePct, tenureMonths, startYear, startMonth, null);
    }
}
