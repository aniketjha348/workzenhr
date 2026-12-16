package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of a TDS/surcharge slab {@code { upToAnnualIncome, rate }} from
 * {@code types.ts}. {@code upToAnnualIncome} is the inclusive upper bound of
 * the income band; the open-ended top band transcribes TS
 * {@code Number.MAX_SAFE_INTEGER} (9007199254740991) exactly.
 */
public record TaxSlab(BigDecimal upToAnnualIncome, BigDecimal rate) {
}
