package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/** Port of {@code LoanScheduleRow} in {@code loan.ts}. Money is paise-rounded. */
public record LoanScheduleRow(
        int periodMonth,
        int periodYear,
        BigDecimal principalPortion,
        BigDecimal interestPortion,
        BigDecimal amount) {
}
