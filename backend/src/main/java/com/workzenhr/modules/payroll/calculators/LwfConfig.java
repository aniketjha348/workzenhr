package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code lwf} section of {@code PayrollRuleConfig} in {@code types.ts}:
 * flat monthly employee/employer amounts, no proration in v1. No statutory
 * amounts ship (LWF presets are intentionally empty, NEEDS-CA-VERIFICATION);
 * a tenant enables LWF only with CA-advised amounts in its own rule config.
 */
public record LwfConfig(Boolean enabled, BigDecimal employeeMonthly, BigDecimal employerMonthly) {

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public LwfConfig overlayOn(LwfConfig base) {
        if (base == null) {
            return this;
        }
        return new LwfConfig(
                enabled != null ? enabled : base.enabled,
                employeeMonthly != null ? employeeMonthly : base.employeeMonthly,
                employerMonthly != null ? employerMonthly : base.employerMonthly);
    }

    public LwfConfig withEnabled(Boolean v) {
        return new LwfConfig(v, employeeMonthly, employerMonthly);
    }

    public LwfConfig withEmployeeMonthly(BigDecimal v) {
        return new LwfConfig(enabled, v, employerMonthly);
    }

    public LwfConfig withEmployerMonthly(BigDecimal v) {
        return new LwfConfig(enabled, employeeMonthly, v);
    }
}
