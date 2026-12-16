package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code WageBaseLine} in {@code salary-components.ts}: the subset of
 * an evaluated component line that {@code wageBasesForComponents} sums.
 */
public record WageBaseLine(
        BigDecimal amount, boolean inPfWage, boolean inEsiWage, boolean inBonusWage) {
}
