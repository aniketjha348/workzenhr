package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of {@code SalaryComponentBasis} in {@code salary-components.ts},
 * extended in Wave AC with the monthly CTC basis. The two-arg constructor
 * keeps the TS oracle shape: there {@code ctc} is absent (null), so
 * {@code PERCENT_OF_CTC} evaluates to 0 exactly like the TS switch default
 * for unknown kinds.
 */
public record SalaryComponentBasis(BigDecimal basic, BigDecimal gross, BigDecimal ctc) {

    public SalaryComponentBasis(BigDecimal basic, BigDecimal gross) {
        this(basic, gross, null);
    }
}
