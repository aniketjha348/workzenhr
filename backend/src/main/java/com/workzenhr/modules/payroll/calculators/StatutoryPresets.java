package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Barrel port of {@code statutory-presets.ts} (re-exports the FY/PT/LWF preset
 * files). Java has no re-export syntax, so this class delegates to
 * {@link StatutoryPresetsFy}, {@link StatutoryPresetsPt} and
 * {@link StatutoryPresetsLwf} and exposes the same constants (same immutable
 * list instances). Callers may use either this facade or the split classes.
 *
 * <p>VENDOR PRESET DATA (master prompt §3.8H): statutory rates ship as
 * pre-configured preset data, exactly like mainstream payroll products
 * (Zoho Payroll model) - tenant-published packs overlay them field-by-field
 * and always win. Rates are versioned data that changes when the law does;
 * no user-side certification step exists or is needed.</p>
 */
public final class StatutoryPresets {

    public static final String PT_PRESETS_LAST_REVIEWED = StatutoryPresetsPt.PT_PRESETS_LAST_REVIEWED;
    public static final long PT_OPEN_ENDED_CAP = StatutoryPresetsPt.PT_OPEN_ENDED_CAP;
    public static final List<PtStatePreset> PT_STATE_PRESETS = StatutoryPresetsPt.PT_STATE_PRESETS;
    public static final List<LwfPreset> LWF_PRESETS = StatutoryPresetsLwf.LWF_PRESETS;
    public static final List<FyStatutoryPreset> FY_STATUTORY_PRESETS = StatutoryPresetsFy.FY_STATUTORY_PRESETS;

    private StatutoryPresets() {
    }

    public static Optional<PtStatePreset> presetByCode(String code) {
        return StatutoryPresetsPt.presetByCode(code);
    }

    public static List<StatutoryPresetsPt.PtSlabRow> presetToSlabRows(PtStatePreset preset) {
        return StatutoryPresetsPt.presetToSlabRows(preset);
    }

    public static BigDecimal februaryPtAmount(BigDecimal slabAmount, List<PtSlab> slabs, BigDecimal februaryAmount) {
        return StatutoryPresetsPt.februaryPtAmount(slabAmount, slabs, februaryAmount);
    }

    public static BigDecimal ptForPreset(PtStatePreset preset, BigDecimal monthlyGross, Integer month) {
        return StatutoryPresetsPt.ptForPreset(preset, monthlyGross, month);
    }

    public static Optional<LwfPreset> lwfPresetForState(String stateCode) {
        return StatutoryPresetsLwf.lwfPresetForState(stateCode);
    }

    public static Optional<FyStatutoryPreset> presetForFinancialYear(String financialYear) {
        return StatutoryPresetsFy.presetForFinancialYear(financialYear);
    }

    public static Optional<String> financialYearForDate(String date) {
        return StatutoryPresetsFy.financialYearForDate(date);
    }
}
