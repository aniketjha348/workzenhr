package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VENDOR PRESET DATA (master prompt §3.8H): statutory rates ship as
 * pre-configured preset data, exactly like mainstream payroll products
 * (Zoho Payroll model) - tenant-published packs overlay them field-by-field
 * and always win. Rates are versioned data that changes when the law does;
 * no user-side certification step exists or is needed.
 *
 * <p>Port of {@code statutory-presets-fy.ts}: per-FY PF/ESI/TDS/Chapter-VI-A
 * preset data transcribed EXACTLY from TS (including the shared
 * {@code PF_PRESET}/{@code ESI_PRESET}/{@code OLD_REGIME_PRESET}/
 * {@code SURCHARGE_PRESET} spreads and the {@code Number.MAX_SAFE_INTEGER}
 * open-ended top slab = 9007199254740991). {@code normalizeRuleConfig} fills
 * MISSING fields from these presets; tenant-published values always win.</p>
 *
 * <p><b>PF ceiling revision (mid-FY design):</b> presets are keyed by financial
 * year, but the ₹15,000 → ₹25,000 EPF ceiling revision took effect mid-FY on
 * 17 Sep 2026. The FY 2026-27 preset therefore carries ₹25,000 (the ceiling
 * in force for most of that FY and for every run created after the revision),
 * while FY 2024-25 / FY 2025-26 keep ₹15,000 so history is not rewritten. The
 * FY-only {@code normalizeRuleConfig(config, fy)} cannot tell Apr–Sep 2026 from
 * Oct 2026 onwards; callers computing a specific pay period must use the
 * period-aware overload in {@code PayrollEngineConfig}, which resolves the
 * ceiling by pay-period start (see {@link #PF_CEILING_25000_FIRST_PAY_PERIOD_START}).</p>
 */
public final class StatutoryPresetsFy {

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private static TaxSlab slab(long upTo, String rate) {
        return new TaxSlab(bd(upTo), bd(rate));
    }

    private static TaxSlab slabMax(String rate) {
        // TS Number.MAX_SAFE_INTEGER = 9007199254740991
        return new TaxSlab(new BigDecimal("9007199254740991"), bd(rate));
    }

    /**
     * Historical PF preset (wage ceiling ₹15,000): FY 2024-25 and FY 2025-26,
     * and FY 2026-27 pay periods before the September 2026 ceiling revision.
     * Kept unchanged so past payslips are never rewritten by a later law change.
     */
    static final PfConfig PF_PRESET = new PfConfig(Boolean.TRUE, bd("0.12"), bd("0.12"), bd(15000));

    /** Date the EPF wage-ceiling revision to ₹25,000 took effect (17 Sep 2026). */
    public static final LocalDate PF_CEILING_25000_EFFECTIVE_FROM = LocalDate.of(2026, 9, 17);

    /**
     * First monthly pay period wholly after {@link #PF_CEILING_25000_EFFECTIVE_FROM}:
     * pay periods starting on/after 1 Oct 2026 use the ₹25,000 ceiling (the
     * September 2026 period, which started before the notification, stays at
     * ₹15,000 — matching the "October 2026 payrolls auto-reflect" treatment).
     */
    public static final LocalDate PF_CEILING_25000_FIRST_PAY_PERIOD_START = LocalDate.of(2026, 10, 1);

    /** PF preset from the ₹25,000 ceiling revision onwards (same 12%/12% rates). */
    static final PfConfig PF_PRESET_25000 =
            new PfConfig(Boolean.TRUE, bd("0.12"), bd("0.12"), bd(25000));

    /**
     * PF preset for a pay period starting on {@code payPeriodStart}: ₹15,000
     * before 1 Oct 2026, ₹25,000 from 1 Oct 2026 onwards (carried forward for
     * later FYs until a future preset supersedes it). A {@code null} start reads
     * as "current law" (₹25,000) — callers that know the period should pass it.
     */
    public static PfConfig pfPresetForPayPeriodStarting(LocalDate payPeriodStart) {
        return isPfCeiling25000ApplicableToPayPeriodStarting(payPeriodStart)
                ? PF_PRESET_25000 : PF_PRESET;
    }

    /** Wage ceiling for a pay period starting on {@code payPeriodStart} (see {@link #pfPresetForPayPeriodStarting}). */
    public static BigDecimal pfWageCeilingForPayPeriodStarting(LocalDate payPeriodStart) {
        return pfPresetForPayPeriodStarting(payPeriodStart).wageCeilingMonthly();
    }

    /** True when the ₹25,000 ceiling governs a pay period starting on {@code payPeriodStart} (null = current law). */
    public static boolean isPfCeiling25000ApplicableToPayPeriodStarting(LocalDate payPeriodStart) {
        return payPeriodStart == null || !payPeriodStart.isBefore(PF_CEILING_25000_FIRST_PAY_PERIOD_START);
    }

    /**
     * Default for the Labour-Codes wages-50% floor by financial year: OFF for
     * FY 2025-26 and earlier (historical presets freeze the behaviour those
     * payslips were computed under; a tenant may still enable it explicitly),
     * ON from FY 2026-27 onwards. A {@code null}/blank/unparseable FY reads as
     * the current default (ON), matching the shipped FY 2026-27 default config.
     */
    public static boolean wages50DefaultForFinancialYear(String financialYear) {
        if (financialYear == null || financialYear.length() < 4) {
            return true;
        }
        try {
            return Integer.parseInt(financialYear.substring(0, 4)) >= 2026;
        } catch (NumberFormatException ex) {
            return true;
        }
    }

    /** Wages-50% default for a pay period starting on {@code payPeriodStart} (by its financial year). */
    public static boolean wages50DefaultForPayPeriodStarting(LocalDate payPeriodStart) {
        if (payPeriodStart == null) {
            return true;
        }
        return wages50DefaultForFinancialYear(
                financialYearForDate(payPeriodStart.toString()).orElse(null));
    }

    static final EsiConfig ESI_PRESET = new EsiConfig(Boolean.TRUE, bd("0.0075"), bd("0.0325"), bd(21000));

    /** TS {@code OLD_REGIME_PRESET}: partial tds, spread into every FY entry. */
    static final TdsConfig OLD_REGIME_PRESET = new TdsConfig(
            null, null, null, null, null, null, null,
            bd(500000), bd(12500), bd(50000),
            List.of(
                    slab(250000, "0"),
                    slab(500000, "0.05"),
                    slab(1000000, "0.2"),
                    slabMax("0.3")),
            null,
            List.of(
                    slab(5000000, "0"),
                    slab(10000000, "0.1"),
                    slab(20000000, "0.15"),
                    slab(50000000, "0.25"),
                    slabMax("0.37")),
            null, bd(300000), bd(500000), null);

    /** TS {@code SURCHARGE_PRESET}: partial tds, spread into every FY entry. */
    static final TdsConfig SURCHARGE_PRESET = new TdsConfig(
            null, null, null, null, null, null, null, null, null, null, null,
            List.of(
                    slab(5000000, "0"),
                    slab(10000000, "0.1"),
                    slab(20000000, "0.15"),
                    slabMax("0.25")),
            null,
            Boolean.TRUE, null, null, null);

    /**
     * Core (new-regime) partial tds for an FY, before the OLD/SURCHARGE spreads.
     * {@code rebateMarginalRelief} is per-FY law, not a constant: 87A marginal
     * relief above the rebate limit began FY2025-26 (Finance Act 2025), so
     * FY2024-25 carries FALSE (Task 10, H3) and FY2025-26 onwards TRUE.
     */
    private static TdsConfig coreTds(long standardDeduction, List<TaxSlab> slabs,
                                     long rebateLimit, long rebateMax, boolean rebateMarginalRelief) {
        TdsConfig core = new TdsConfig(
                null, bd(standardDeduction), slabs, bd("0.04"),
                bd(rebateLimit), bd(rebateMax), rebateMarginalRelief,
                null, null, null, null, null, null, null, null, null, null);
        // TS spread order: core fields, ...OLD_REGIME_PRESET, ...SURCHARGE_PRESET
        return SURCHARGE_PRESET.overlayOn(OLD_REGIME_PRESET.overlayOn(core));
    }

    private static List<TaxSlab> slabs2025_26() {
        return List.of(
                slab(400000, "0"),
                slab(800000, "0.05"),
                slab(1200000, "0.1"),
                slab(1600000, "0.15"),
                slab(2000000, "0.2"),
                slab(2400000, "0.25"),
                slabMax("0.3"));
    }

    /** TS {@code FY_STATUTORY_PRESETS} — transcribed exactly, order preserved. */
    public static final List<FyStatutoryPreset> FY_STATUTORY_PRESETS = List.of(
            new FyStatutoryPreset(
                    "2024-25",
                    "FY 2024-25 (Finance Act 2024)",
                    "Finance Act 2024 (Income-tax Act, 1961): new-regime slabs 3/7/10/12/15L, ₹75,000 standard deduction, 87A rebate to ₹7,00,000 (max ₹25,000), no marginal relief (began FY2025-26)",
                    PF_PRESET, ESI_PRESET,
                    coreTds(75000, List.of(
                            slab(300000, "0"),
                            slab(700000, "0.05"),
                            slab(1000000, "0.1"),
                            slab(1200000, "0.15"),
                            slab(1500000, "0.2"),
                            slabMax("0.3")), 700000, 25000, false),
                    ChapterVIACaps.CHAPTER_VIA_CAPS),
            new FyStatutoryPreset(
                    "2025-26",
                    "FY 2025-26 (Finance Act 2025)",
                    "Finance Act 2025 (Income-tax Act, 1961): new-regime slabs 4/8/12/16/20/24L, ₹75,000 standard deduction, 87A rebate to ₹12,00,000 (max ₹60,000) with marginal relief",
                    PF_PRESET, ESI_PRESET,
                    coreTds(75000, slabs2025_26(), 1200000, 60000, true),
                    ChapterVIACaps.CHAPTER_VIA_CAPS),
            new FyStatutoryPreset(
                    "2026-27",
                    "FY 2026-27 (Income-tax Act 2025)",
                    "Income-tax Act 2025 (in force 2026-04-01) renumbering; Finance Act 2026 left FY2025-26 slabs, standard deduction and rebate unchanged — identical TDS figures to FY2025-26. EPF wage ceiling ₹25,000 effective 2026-09-17 (first full pay period: Oct 2026; earlier FY2026-27 periods stay at ₹15,000 via pfPresetForPayPeriodStarting)",
                    PF_PRESET_25000, ESI_PRESET,
                    coreTds(75000, slabs2025_26(), 1200000, 60000, true),
                    ChapterVIACaps.CHAPTER_VIA_CAPS));

    private static final Pattern ISO_DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");

    private StatutoryPresetsFy() {
    }

    /** TS {@code presetForFinancialYear(financialYear)} — empty where TS returns {@code undefined}. */
    public static Optional<FyStatutoryPreset> presetForFinancialYear(String financialYear) {
        if (financialYear == null || financialYear.isEmpty()) {
            return Optional.empty();
        }
        return FY_STATUTORY_PRESETS.stream()
                .filter(p -> p.financialYear().equals(financialYear))
                .findFirst();
    }

    /** TS {@code financialYearForDate(date)} for a "YYYY-MM-DD" date. */
    public static Optional<String> financialYearForDate(String date) {
        Matcher m = ISO_DATE.matcher(date == null ? "" : date);
        if (!m.matches()) {
            return Optional.empty();
        }
        int year = Integer.parseInt(m.group(1));
        int month = Integer.parseInt(m.group(2));
        int startYear = month >= 4 ? year : year - 1;
        return Optional.of(startYear + "-" + String.format("%02d", (startYear + 1) % 100));
    }
}
