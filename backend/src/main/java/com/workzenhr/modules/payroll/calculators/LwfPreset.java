package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code LwfPreset} type in {@code statutory-presets-lwf.ts}.
 * {@code source} is nullable (TS optional).
 */
public record LwfPreset(String state, BigDecimal employeeMonthly, BigDecimal employerMonthly, String source) {

    public LwfPreset(String state, BigDecimal employeeMonthly, BigDecimal employerMonthly) {
        this(state, employeeMonthly, employerMonthly, null);
    }
}
