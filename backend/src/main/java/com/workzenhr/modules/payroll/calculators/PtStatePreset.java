package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/**
 * Port of {@code PtStatePreset} in {@code statutory-presets-pt.ts}.
 * {@code frequency} ("MONTHLY"|"HALF_YEARLY"|"ANNUAL") and {@code confidence}
 * ("HIGH"|"MEDIUM") stay as Strings, mirroring the TS string unions.
 * {@code februaryAmount}/{@code annualCap} are nullable (TS optional).
 */
public record PtStatePreset(
        String code,
        String name,
        String frequency,
        List<PtSlabPreset> slabs,
        BigDecimal februaryAmount,
        BigDecimal annualCap,
        String effectiveFrom,
        String confidence,
        String note) {

    public PtStatePreset {
        slabs = slabs == null ? List.of() : List.copyOf(slabs);
    }
}
