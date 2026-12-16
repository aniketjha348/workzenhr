package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code esi} section of {@code PayrollRuleConfig} in {@code types.ts}.
 * Nullable fields represent missing keys in a partial config (see {@link PfConfig}).
 */
public record EsiConfig(
        Boolean enabled,
        BigDecimal employeeRate,
        BigDecimal employerRate,
        BigDecimal grossThresholdMonthly) {

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    /** Field-by-field spread overlay (see {@link PfConfig#overlayOn}). */
    public EsiConfig overlayOn(EsiConfig base) {
        if (base == null) {
            return this;
        }
        return new EsiConfig(
                enabled != null ? enabled : base.enabled,
                employeeRate != null ? employeeRate : base.employeeRate,
                employerRate != null ? employerRate : base.employerRate,
                grossThresholdMonthly != null ? grossThresholdMonthly : base.grossThresholdMonthly);
    }

    public EsiConfig withEnabled(Boolean v) {
        return new EsiConfig(v, employeeRate, employerRate, grossThresholdMonthly);
    }

    public EsiConfig withEmployeeRate(BigDecimal v) {
        return new EsiConfig(enabled, v, employerRate, grossThresholdMonthly);
    }

    public EsiConfig withEmployerRate(BigDecimal v) {
        return new EsiConfig(enabled, employeeRate, v, grossThresholdMonthly);
    }

    public EsiConfig withGrossThresholdMonthly(BigDecimal v) {
        return new EsiConfig(enabled, employeeRate, employerRate, v);
    }
}
