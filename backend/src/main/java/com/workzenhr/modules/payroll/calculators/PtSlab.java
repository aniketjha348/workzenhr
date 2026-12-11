package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of a professional-tax slab {@code { upToGrossMonthly, amount }} from
 * {@code PayrollRuleConfig.professionalTax.slabs} in {@code types.ts}.
 * {@code upToGrossMonthly} is the inclusive upper bound of monthly gross.
 */
public record PtSlab(BigDecimal upToGrossMonthly, BigDecimal amount) {
}
