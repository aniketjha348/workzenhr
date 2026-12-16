package com.workzenhr.modules.payroll.calculators;

/**
 * Port of the {@code FyStatutoryPreset} interface in {@code statutory-presets-fy.ts}.
 * {@code tds} is a <em>partial</em> {@link TdsConfig} in TS ({@code Partial<...>}):
 * unset fields are {@code null} here and only fill gaps in {@code normalizeRuleConfig}.
 */
public record FyStatutoryPreset(
        String financialYear,
        String label,
        String source,
        PfConfig pf,
        EsiConfig esi,
        TdsConfig tds,
        ChapterVIACaps chapterVIACaps) {
}
