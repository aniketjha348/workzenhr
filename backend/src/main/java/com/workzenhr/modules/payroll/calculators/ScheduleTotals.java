package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/** Port of the {@code scheduleTotals} return shape in {@code loan.ts}. */
public record ScheduleTotals(BigDecimal principal, BigDecimal interest, BigDecimal amount) {
}
