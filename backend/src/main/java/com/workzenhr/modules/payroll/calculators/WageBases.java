package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/** Port of {@code WageBases} in {@code salary-components.ts}. */
public record WageBases(BigDecimal pfWage, BigDecimal esiWage, BigDecimal bonusWage) {
}
