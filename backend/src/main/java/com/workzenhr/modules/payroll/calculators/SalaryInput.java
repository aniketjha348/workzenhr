package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code SalaryInput} interface in {@code payroll-engine-shared.ts}.
 * Money is {@link BigDecimal}. A {@code null} component is the Java analogue of
 * TS {@code NaN}/absent: calculators treat it as 0 via
 * {@link PayrollEngineShared#nonNeg(BigDecimal)} (TS {@code nonNeg} maps
 * non-finite numbers to 0; {@code BigDecimal} cannot be NaN).
 *
 * <p>Field names mirror the TS 4-bucket salary structure and
 * {@code SalaryStructureResponse} in {@code com.workzenhr.modules.payroll.application}.</p>
 */
public record SalaryInput(
        BigDecimal basicMonthly,
        BigDecimal hraMonthly,
        BigDecimal otherAllowancesMonthly,
        BigDecimal variablePayMonthly) {

    public static SalaryInput zero() {
        return new SalaryInput(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public static SalaryInput basicOnly(BigDecimal basicMonthly) {
        return new SalaryInput(basicMonthly, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
