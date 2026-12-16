package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code PtSlabPreset} in {@code statutory-presets-pt.ts}.
 * {@code upToMonthlyGross} is the inclusive upper bound of monthly gross;
 * {@code null} = open-ended top band (TS {@code null}).
 */
public record PtSlabPreset(BigDecimal upToMonthlyGross, BigDecimal amount) {
}
