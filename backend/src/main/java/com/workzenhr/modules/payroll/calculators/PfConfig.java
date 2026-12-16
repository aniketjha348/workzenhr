package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the {@code pf} section of {@code PayrollRuleConfig} in
 * {@code types.ts}. Fields are boxed/nullable so a partial (legacy) config can
 * be represented before {@code normalizeRuleConfig} back-fills it — TS achieves
 * the same with missing keys. Rates are {@link BigDecimal} fractions
 * (0.12 = 12%), transcribed exactly from TS literals.
 */
public record PfConfig(
        Boolean enabled,
        BigDecimal employeeRate,
        BigDecimal employerRate,
        BigDecimal wageCeilingMonthly) {

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    /** Field-by-field spread overlay: this config wins where non-null, else {@code base}. Mirrors TS {@code {...base, ...this}}. */
    public PfConfig overlayOn(PfConfig base) {
        if (base == null) {
            return this;
        }
        return new PfConfig(
                enabled != null ? enabled : base.enabled,
                employeeRate != null ? employeeRate : base.employeeRate,
                employerRate != null ? employerRate : base.employerRate,
                wageCeilingMonthly != null ? wageCeilingMonthly : base.wageCeilingMonthly);
    }

    public PfConfig withEnabled(Boolean v) {
        return new PfConfig(v, employeeRate, employerRate, wageCeilingMonthly);
    }

    public PfConfig withEmployeeRate(BigDecimal v) {
        return new PfConfig(enabled, v, employerRate, wageCeilingMonthly);
    }

    public PfConfig withEmployerRate(BigDecimal v) {
        return new PfConfig(enabled, employeeRate, v, wageCeilingMonthly);
    }

    public PfConfig withWageCeilingMonthly(BigDecimal v) {
        return new PfConfig(enabled, employeeRate, employerRate, v);
    }
}
