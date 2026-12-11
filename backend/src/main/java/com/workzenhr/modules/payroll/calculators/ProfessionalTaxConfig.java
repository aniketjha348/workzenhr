package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/**
 * Port of the {@code professionalTax} section of {@code PayrollRuleConfig} in
 * {@code types.ts}. {@code februaryAmount} / {@code annualCap} are nullable
 * (unset in TS). {@code slabs} is nullable in a partial config and is
 * defensively copied (unmodifiable) when present; {@code normalizeRuleConfig}
 * replaces it with a sorted copy, never mutating the input list.
 */
public record ProfessionalTaxConfig(
        Boolean enabled,
        List<PtSlab> slabs,
        BigDecimal februaryAmount,
        BigDecimal annualCap) {

    public ProfessionalTaxConfig {
        slabs = slabs == null ? null : List.copyOf(slabs);
    }

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    /** Field-by-field spread overlay (see {@link PfConfig#overlayOn}); slabs win when present. */
    public ProfessionalTaxConfig overlayOn(ProfessionalTaxConfig base) {
        if (base == null) {
            return this;
        }
        return new ProfessionalTaxConfig(
                enabled != null ? enabled : base.enabled,
                slabs != null ? slabs : base.slabs,
                februaryAmount != null ? februaryAmount : base.februaryAmount,
                annualCap != null ? annualCap : base.annualCap);
    }

    public ProfessionalTaxConfig withEnabled(Boolean v) {
        return new ProfessionalTaxConfig(v, slabs, februaryAmount, annualCap);
    }

    public ProfessionalTaxConfig withSlabs(List<PtSlab> v) {
        return new ProfessionalTaxConfig(enabled, v, februaryAmount, annualCap);
    }

    public ProfessionalTaxConfig withFebruaryAmount(BigDecimal v) {
        return new ProfessionalTaxConfig(enabled, slabs, v, annualCap);
    }

    public ProfessionalTaxConfig withAnnualCap(BigDecimal v) {
        return new ProfessionalTaxConfig(enabled, slabs, februaryAmount, v);
    }
}
