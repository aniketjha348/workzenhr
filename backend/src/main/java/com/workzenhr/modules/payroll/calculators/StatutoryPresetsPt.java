package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * VENDOR PRESET DATA (master prompt §3.8H): statutory rates ship as
 * pre-configured preset data, exactly like mainstream payroll products
 * (Zoho Payroll model) - tenant-published packs overlay them field-by-field
 * and always win. Rates are versioned data that changes when the law does;
 * no user-side certification step exists or is needed.
 *
 * <p>Port of {@code statutory-presets-pt.ts}: state PT slab presets transcribed
 * EXACTLY from TS (slabs, February amounts, annual caps, notes, effective
 * dates, confidence), plus {@code presetByCode}, {@code presetToSlabRows},
 * {@code februaryPtAmount} and {@code ptForPreset} with identical semantics.</p>
 *
 * <p><b>Rounding:</b> PT amounts are whole rupees in TS and are returned
 * unrounded here (no {@code round}/{@code round2} is applied in the TS file);
 * values flow into the engine's whole-rupee arithmetic unchanged.</p>
 */
public final class StatutoryPresetsPt {

    /** TS {@code PT_PRESETS_LAST_REVIEWED}. */
    public static final String PT_PRESETS_LAST_REVIEWED = "2026-12-08";

    /** TS {@code PT_OPEN_ENDED_CAP = 9_999_999} — engine-safe cap for an open-ended band. */
    public static final long PT_OPEN_ENDED_CAP = 9_999_999L;

    /** Row returned by {@link #presetToSlabRows} (TS {@code { upTo: string, value: string }}). */
    public record PtSlabRow(String upTo, String value) {
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }

    private static PtSlabPreset slab(Long upTo, long amount) {
        return new PtSlabPreset(upTo == null ? null : bd(upTo), bd(amount));
    }

    /** TS {@code PT_STATE_PRESETS} — transcribed exactly, order preserved (MH, KA, GJ, AP, TS, DL, UP, HR). */
    public static final List<PtStatePreset> PT_STATE_PRESETS = List.of(
            new PtStatePreset(
                    "MH", "Maharashtra", "MONTHLY",
                    List.of(slab(7500L, 0), slab(10000L, 175), slab(null, 200)),
                    bd(300), bd(2500), "2026-04-01", "HIGH",
                    "Men. Women earning up to ₹25,000/month are exempt (since Apr 2023). ₹300 in February."),
            new PtStatePreset(
                    "KA", "Karnataka", "MONTHLY",
                    List.of(slab(24999L, 0), slab(null, 200)),
                    bd(300), bd(2400), "2026-04-01", "HIGH",
                    "Nil up to ₹24,999/month. ₹300 in February."),
            new PtStatePreset(
                    "GJ", "Gujarat", "MONTHLY",
                    List.of(slab(5999L, 0), slab(8999L, 80), slab(11999L, 150), slab(null, 200)),
                    null, bd(2400), "2026-04-01", "HIGH",
                    "Monthly slabs on gross salary."),
            new PtStatePreset(
                    "AP", "Andhra Pradesh", "MONTHLY",
                    List.of(slab(15000L, 0), slab(20000L, 150), slab(null, 200)),
                    null, bd(2400), "2026-04-01", "HIGH",
                    "Same slab structure as Telangana (undivided AP Act)."),
            new PtStatePreset(
                    "TS", "Telangana", "MONTHLY",
                    List.of(slab(15000L, 0), slab(20000L, 150), slab(null, 200)),
                    null, bd(2400), "2026-04-01", "HIGH",
                    "Nil up to ₹15,000/month."),
            new PtStatePreset(
                    "DL", "Delhi", "MONTHLY",
                    List.of(slab(null, 0)),
                    null, null, "2026-04-01", "HIGH",
                    "Professional tax is not levied on salaried employees."),
            new PtStatePreset(
                    "UP", "Uttar Pradesh", "MONTHLY",
                    List.of(slab(null, 0)),
                    null, null, "2026-04-01", "HIGH",
                    "Professional tax is not levied on salaried employees."),
            new PtStatePreset(
                    "HR", "Haryana", "MONTHLY",
                    List.of(slab(null, 0)),
                    null, null, "2026-04-01", "HIGH",
                    "Professional tax is not levied on salaried employees."));

    private StatutoryPresetsPt() {
    }

    /** TS {@code presetByCode(code?)} — empty where TS returns {@code undefined} (null/empty code). */
    public static Optional<PtStatePreset> presetByCode(String code) {
        if (code == null || code.isEmpty()) {
            return Optional.empty();
        }
        return PT_STATE_PRESETS.stream().filter(p -> p.code().equals(code)).findFirst();
    }

    /**
     * TS {@code presetToSlabRows(preset)}: string rows the rule editor edits.
     * Open-ended bands use {@link #PT_OPEN_ENDED_CAP}. TS {@code String(amount)}
     * on whole-rupee amounts is reproduced with {@code stripTrailingZeros} so
     * e.g. {@code 175} stays {@code "175"} regardless of construction scale.
     */
    public static List<PtSlabRow> presetToSlabRows(PtStatePreset preset) {
        return preset.slabs().stream()
                .map(s -> new PtSlabRow(
                        s.upToMonthlyGross() == null
                                ? String.valueOf(PT_OPEN_ENDED_CAP)
                                : s.upToMonthlyGross().stripTrailingZeros().toPlainString(),
                        s.amount() == null ? "0" : s.amount().stripTrailingZeros().toPlainString()))
                .toList();
    }

    /**
     * TS {@code februaryPtAmount(slabAmount, slabs, februaryAmount)} (config-slab overload):
     * the February top-up applies only to the highest band; a nil slab stays nil
     * and a middle band keeps its own rate.
     */
    public static BigDecimal februaryPtAmount(BigDecimal slabAmount, List<PtSlab> slabs, BigDecimal februaryAmount) {
        BigDecimal topAmount = BigDecimal.ZERO;
        if (slabs != null) {
            for (PtSlab s : slabs) {
                BigDecimal a = PayrollEngineShared.orZero(s.amount());
                if (a.compareTo(topAmount) > 0) {
                    topAmount = a;
                }
            }
        }
        return februaryPtAmount(slabAmount, topAmount, februaryAmount);
    }

    /**
     * Shared TS logic given the precomputed top slab amount. (A preset-slab
     * overload cannot coexist with the config-slab one in Java — identical
     * erasure — so {@link #ptForPreset} computes the top amount itself.)
     */
    private static BigDecimal februaryPtAmount(BigDecimal slabAmount, BigDecimal topAmount, BigDecimal februaryAmount) {
        if (februaryAmount == null) {
            return PayrollEngineShared.orZero(slabAmount);
        }
        BigDecimal slab = PayrollEngineShared.orZero(slabAmount);
        return slab.signum() > 0 && slab.compareTo(topAmount) == 0
                ? PayrollEngineShared.maxZero(februaryAmount)
                : slab;
    }

    /**
     * TS {@code ptForPreset(preset, monthlyGross, month?)}: February (month 2)
     * can carry the preset's February amount. The annual cap deliberately is
     * not applied here (it needs YTD figures owned by the payroll run).
     */
    public static BigDecimal ptForPreset(PtStatePreset preset, BigDecimal monthlyGross, Integer month) {
        BigDecimal gross = PayrollEngineShared.orZero(monthlyGross);
        if (gross.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal base = BigDecimal.ZERO;
        for (PtSlabPreset s : preset.slabs()) {
            if (s.upToMonthlyGross() == null || gross.compareTo(s.upToMonthlyGross()) <= 0) {
                base = PayrollEngineShared.orZero(s.amount());
                break;
            }
        }
        if (month != null && month == 2) {
            BigDecimal topAmount = BigDecimal.ZERO;
            for (PtSlabPreset s : preset.slabs()) {
                BigDecimal a = PayrollEngineShared.orZero(s.amount());
                if (a.compareTo(topAmount) > 0) {
                    topAmount = a;
                }
            }
            return februaryPtAmount(base, topAmount, preset.februaryAmount());
        }
        return base;
    }

    public static BigDecimal ptForPreset(PtStatePreset preset, BigDecimal monthlyGross) {
        return ptForPreset(preset, monthlyGross, null);
    }
}
