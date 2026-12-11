package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/** Port of the {@code gratuity} section of {@code PayrollRuleConfig} in {@code types.ts}. */
public record GratuityConfig(Boolean enabled, BigDecimal provisionRate) {

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public GratuityConfig overlayOn(GratuityConfig base) {
        if (base == null) {
            return this;
        }
        return new GratuityConfig(
                enabled != null ? enabled : base.enabled,
                provisionRate != null ? provisionRate : base.provisionRate);
    }

    public GratuityConfig withEnabled(Boolean v) {
        return new GratuityConfig(v, provisionRate);
    }

    public GratuityConfig withProvisionRate(BigDecimal v) {
        return new GratuityConfig(enabled, v);
    }
}
