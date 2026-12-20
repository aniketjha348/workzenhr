package com.workzenhr.modules.payroll.calculators;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * VENDOR PRESET DATA (master prompt §3.8H): statutory rates ship as
 * pre-configured preset data, exactly like mainstream payroll products
 * (Zoho Payroll model) - tenant-published packs overlay them field-by-field
 * and always win. Rates are versioned data that changes when the law does;
 * no user-side certification step exists or is needed.
 *
 * <p>Port of {@code payroll-engine-config.ts}: {@code DEFAULT_PAYROLL_RULE_CONFIG}
 * (the shipped FY 2026-27 vendor preset, transcribed exactly — TS
 * {@code Number.MAX_SAFE_INTEGER} top slabs are 9007199254740991) and
 * {@code normalizeRuleConfig}.
 *
 * <p>Statutory rates are configuration DATA (versioned per tenant rule), never
 * hardcoded in the engine math; the defaults below are the TS vendor preset,
 * overridable per tenant rule version and selectable per financial year.</p>
 *
 * <p><b>normalizeRuleConfig mapping:</b> TS spreads are mirrored by the
 * {@code overlayOn} methods on each config record (non-null field wins).
 * TS "unknown keys are preserved (spread first)" has no Java analogue — records
 * have a fixed shape, so unknown JSON keys are dropped at this boundary; the
 * service layer owns JSON (de)serialisation. A {@code null} config is treated
 * as an empty partial (TS would throw on {@code null.pf}; noted divergence,
 * only reachable by Java callers passing null).</p>
 */
public final class PayrollEngineConfig {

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
        return new TaxSlab(new BigDecimal("9007199254740991"), bd(rate));
    }

    /**
     * TS {@code DEFAULT_PAYROLL_RULE_CONFIG} — the shipped FY 2026-27 vendor
     * preset. Two FY 2026-27 currency updates vs the original TS transcription:
     * the EPF wage ceiling is ₹25,000 (revision effective 17 Sep 2026; see
     * {@link StatutoryPresetsFy}) and the Labour-Codes wages-50% floor defaults
     * ON. Historical FY presets (2024-25 / 2025-26) still resolve to ₹15,000 /
     * floor OFF in {@link #normalizeRuleConfig(PayrollRuleConfig, String)}, and
     * a tenant-published value always wins over both defaults.
     */
    public static final PayrollRuleConfig DEFAULT_PAYROLL_RULE_CONFIG = new PayrollRuleConfig(
            new PfConfig(Boolean.TRUE, bd("0.12"), bd("0.12"), bd(25000)),
            new EsiConfig(Boolean.TRUE, bd("0.0075"), bd("0.0325"), bd(21000)),
            new ProfessionalTaxConfig(
                    Boolean.TRUE,
                    List.of(
                            new PtSlab(bd(12000), bd(0)),
                            new PtSlab(bd(15000), bd(150)),
                            new PtSlab(bd(999999999), bd(200))),
                    null, null),
            new TdsConfig(
                    Boolean.TRUE,
                    bd(75000),
                    List.of(
                            slab(400000, "0"),
                            slab(800000, "0.05"),
                            slab(1200000, "0.1"),
                            slab(1600000, "0.15"),
                            slab(2000000, "0.2"),
                            slab(2400000, "0.25"),
                            slabMax("0.3")),
                    bd("0.04"),
                    bd(1200000), bd(60000), Boolean.TRUE,
                    bd(500000), bd(12500),
                    bd(50000),
                    List.of(
                            slab(250000, "0"),
                            slab(500000, "0.05"),
                            slab(1000000, "0.2"),
                            slabMax("0.3")),
                    List.of(
                            slab(5000000, "0"),
                            slab(10000000, "0.1"),
                            slab(20000000, "0.15"),
                            slabMax("0.25")),
                    List.of(
                            slab(5000000, "0"),
                            slab(10000000, "0.1"),
                            slab(20000000, "0.15"),
                            slab(50000000, "0.25"),
                            slabMax("0.37")),
                    Boolean.TRUE,
                    bd(300000), bd(500000),
                    null),
            new GratuityConfig(Boolean.TRUE, bd("0.0481")),
            new Wages50Config(Boolean.TRUE),
            new LwfConfig(Boolean.FALSE, bd(0), bd(0)),
            new StatutoryBonusConfig(
                    Boolean.TRUE, bd(21000), bd(7000), bd("0.0833"), bd("0.2")),
            new PayrollProcessingConfig("ACTUAL", null, PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD));

    private PayrollEngineConfig() {
    }

    /** TS {@code normalizeRuleConfig(config)} (no financial year). */
    public static PayrollRuleConfig normalizeRuleConfig(PayrollRuleConfig config) {
        return normalizeRuleConfigInternal(config, (String) null);
    }

    /**
     * Explicit financial year. A non-null, non-blank FY that has NO shipped
     * preset (for example FY 2027-28 before the Finance Act lands) is a
     * programming/config error and throws: silently computing a future FY's
     * payroll on the current FY's rates is exactly the failure mode this
     * guard exists to prevent. A null FY keeps the documented "no FY"
     * behaviour (shipped defaults).
     */
    public static PayrollRuleConfig normalizeRuleConfig(PayrollRuleConfig config, String financialYear) {
        requireKnownFinancialYear(financialYear);
        return normalizeRuleConfigInternal(config, financialYear);
    }

    /**
     * Guards against the silent-fallback failure mode: an explicit financial
     * year with no shipped statutory preset. Computing a payroll run for an
     * un-preset FY on the CURRENT FY's rates would mis-state PF/ESI/TDS with
     * nothing on the payslip to show it, so callers must fail loudly instead.
     * Null/blank is the documented "no FY given" case and stays allowed.
     *
     * @throws BusinessException (400 {@code VALIDATION_FAILED}) when
     *         {@code financialYear} is neither null nor blank and has no preset
     *         in {@link StatutoryPresetsFy#FY_STATUTORY_PRESETS}
     */
    public static void requireKnownFinancialYear(String financialYear) {
        if (financialYear == null || financialYear.isBlank()) {
            return;
        }
        if (StatutoryPresetsFy.presetForFinancialYear(financialYear).isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "no statutory preset for financial year '" + financialYear
                    + "': refusing to compute on another FY's rates. Add the FY to StatutoryPresetsFy"
                    + " (source-cited) or pass a null FY to use the shipped defaults explicitly.");
        }
    }

    /**
     * TS {@code normalizeRuleConfig(config, financialYear?)}: older/partial rule
     * configs are upgraded per-section with defaults, field-by-field. When a
     * preset exists for the FY, pf/esi/tds defaults come from that preset
     * (stored tenant values always win). Slabs are sorted ascending by cap on
     * copies — the input config is never mutated.
     *
     * <p><b>Unknown FY:</b> a non-null, non-blank FY with no shipped preset
     * throws {@link BusinessException} (400 {@code VALIDATION_FAILED}; see the
     * public overload above).
     * A null FY falls back to {@link #DEFAULT_PAYROLL_RULE_CONFIG}.</p>
     *
     * <p><b>FY-only ceiling semantics:</b> a financial-year string cannot
     * distinguish the pre-revision months of FY 2026-27 (Apr–Sep 2026) from the
     * post-revision months, so the FY 2026-27 preset carries the current
     * ₹25,000 ceiling and this overload returns it for the whole FY. Callers
     * computing a known pay period (in particular a recalculation of an
     * Apr–Sep 2026 period) must use
     * {@link #normalizeRuleConfig(PayrollRuleConfig, LocalDate)} instead, which
     * resolves the ceiling by pay-period start. The wages-50% default is
     * FY-based (ON from FY 2026-27, OFF for FY 2025-26 and earlier) in both.</p>
     */
    private static PayrollRuleConfig normalizeRuleConfigInternal(PayrollRuleConfig config, String financialYear) {
        PayrollRuleConfig cfg = config == null ? PayrollRuleConfig.empty() : config;
        // Per-FY defaults (TS `d`).
        PayrollRuleConfig d;
        var preset = StatutoryPresetsFy.presetForFinancialYear(financialYear);
        if (preset.isPresent()) {
            FyStatutoryPreset p = preset.get();
            TdsConfig presetTds = p.tds() == null
                    ? DEFAULT_PAYROLL_RULE_CONFIG.tds().withChapterVIACaps(p.chapterVIACaps())
                    : p.tds().overlayOn(DEFAULT_PAYROLL_RULE_CONFIG.tds()).withChapterVIACaps(p.chapterVIACaps());
            d = new PayrollRuleConfig(
                    p.pf(), p.esi(),
                    DEFAULT_PAYROLL_RULE_CONFIG.professionalTax(),
                    presetTds,
                    DEFAULT_PAYROLL_RULE_CONFIG.gratuity(),
                    // FY-based wages-50% default (ON from FY 2026-27; historical
                    // FY presets stay OFF so past payslips are not rewritten).
                    // A tenant-published wages50.enabled still wins below.
                    new Wages50Config(StatutoryPresetsFy.wages50DefaultForFinancialYear(financialYear)),
                    DEFAULT_PAYROLL_RULE_CONFIG.lwf(),
                    DEFAULT_PAYROLL_RULE_CONFIG.statutoryBonus(),
                    DEFAULT_PAYROLL_RULE_CONFIG.processing());
        } else {
            d = DEFAULT_PAYROLL_RULE_CONFIG;
        }

        PfConfig pf = cfg.pf() == null ? d.pf() : cfg.pf().overlayOn(d.pf());
        EsiConfig esi = cfg.esi() == null ? d.esi() : cfg.esi().overlayOn(d.esi());

        ProfessionalTaxConfig ptBase = d.professionalTax();
        ProfessionalTaxConfig ptSrc = cfg.professionalTax();
        ProfessionalTaxConfig professionalTax = new ProfessionalTaxConfig(
                ptSrc != null && ptSrc.enabled() != null ? ptSrc.enabled() : ptBase.enabled(),
                sortedPtSlabs(ptSrc != null && ptSrc.slabs() != null ? ptSrc.slabs() : ptBase.slabs()),
                ptSrc != null && ptSrc.februaryAmount() != null ? ptSrc.februaryAmount()
                        : (ptBase == null ? null : ptBase.februaryAmount()),
                ptSrc != null && ptSrc.annualCap() != null ? ptSrc.annualCap()
                        : (ptBase == null ? null : ptBase.annualCap()));

        TdsConfig tdsBase = d.tds();
        TdsConfig tdsMerged = cfg.tds() == null ? tdsBase : cfg.tds().overlayOn(tdsBase);
        TdsConfig tds = new TdsConfig(
                tdsMerged.enabled(),
                tdsMerged.standardDeductionAnnual(),
                sortedTaxSlabs(tdsMerged.slabs()),
                tdsMerged.cessRate(),
                tdsMerged.rebateLimitAnnual(),
                tdsMerged.rebateMaxAmount(),
                tdsMerged.rebateMarginalRelief(),
                tdsMerged.oldRebateLimitAnnual(),
                tdsMerged.oldRebateMaxAmount(),
                tdsMerged.oldStandardDeductionAnnual(),
                sortedTaxSlabs(tdsMerged.oldSlabs()),
                sortedTaxSlabs(tdsMerged.surchargeSlabs()),
                sortedTaxSlabs(tdsMerged.oldSurchargeSlabs()),
                tdsMerged.marginalRelief(),
                tdsMerged.seniorBasicExemptionAnnual(),
                tdsMerged.verySeniorBasicExemptionAnnual(),
                tdsMerged.chapterVIACaps());

        GratuityConfig gratuity = cfg.gratuity() == null ? d.gratuity() : cfg.gratuity().overlayOn(d.gratuity());

        // TS: wages50: { enabled: false, ...(d.wages50 ?? {}), ...(config.wages50 ?? {}) }
        Boolean wages50Enabled = Boolean.FALSE;
        if (d.wages50() != null && d.wages50().enabled() != null) {
            wages50Enabled = d.wages50().enabled();
        }
        if (cfg.wages50() != null && cfg.wages50().enabled() != null) {
            wages50Enabled = cfg.wages50().enabled();
        }
        Wages50Config wages50 = new Wages50Config(wages50Enabled);

        // TS: lwf: { enabled: false, employeeMonthly: 0, employerMonthly: 0, ...(d.lwf ?? {}), ...(config.lwf ?? {}) }
        LwfConfig lwf = new LwfConfig(Boolean.FALSE, BigDecimal.ZERO, BigDecimal.ZERO);
        if (d.lwf() != null) {
            lwf = d.lwf().overlayOn(lwf);
        }
        if (cfg.lwf() != null) {
            lwf = cfg.lwf().overlayOn(lwf);
        }

        StatutoryBonusConfig statutoryBonus = cfg.statutoryBonus() == null
                ? d.statutoryBonus()
                : cfg.statutoryBonus().overlayOn(d.statutoryBonus());

        PayrollProcessingConfig processingDefault =
                new PayrollProcessingConfig("ACTUAL", null, PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD);
        PayrollProcessingConfig processing = cfg.processing() == null
                ? (d.processing() == null ? processingDefault : d.processing())
                : cfg.processing().overlayOn(d.processing() == null ? processingDefault : d.processing());

        return new PayrollRuleConfig(pf, esi, professionalTax, tds, gratuity, wages50, lwf, statutoryBonus, processing);
    }

    /**
     * Period-aware normalize: like {@link #normalizeRuleConfig(PayrollRuleConfig, String)}
     * with the FY derived from {@code payPeriodStart}, except the PF wage-ceiling
     * default is resolved for that pay period — ₹15,000 for periods starting
     * before 1 Oct 2026, ₹25,000 from 1 Oct 2026 onwards (see
     * {@link StatutoryPresetsFy#PF_CEILING_25000_FIRST_PAY_PERIOD_START}). A
     * tenant-published {@code pf.wageCeilingMonthly} always wins, in every
     * period. A {@code null} period start delegates to the FY-only overload
     * (current-law defaults).
     */
    public static PayrollRuleConfig normalizeRuleConfig(PayrollRuleConfig config, LocalDate payPeriodStart) {
        if (payPeriodStart == null) {
            return normalizeRuleConfig(config, (String) null);
        }
        String financialYear = StatutoryPresetsFy.financialYearForDate(payPeriodStart.toString()).orElse(null);
        PayrollRuleConfig normalized = normalizeRuleConfig(config, financialYear);
        boolean tenantCeilingWins = config != null && config.pf() != null
                && config.pf().wageCeilingMonthly() != null;
        if (tenantCeilingWins || normalized.pf() == null) {
            return normalized;
        }
        BigDecimal periodCeiling = StatutoryPresetsFy.pfWageCeilingForPayPeriodStarting(payPeriodStart);
        if (periodCeiling.compareTo(PayrollEngineShared.orZero(normalized.pf().wageCeilingMonthly())) == 0) {
            return normalized;
        }
        return normalized.withPf(normalized.pf().withWageCeilingMonthly(periodCeiling));
    }

    /** Sorted copy ascending by cap (null caps last — TS sort would see NaN; defensive only). */
    private static List<PtSlab> sortedPtSlabs(List<PtSlab> slabs) {
        if (slabs == null) {
            return List.of();
        }
        List<PtSlab> copy = new ArrayList<>(slabs);
        copy.sort(Comparator.comparing(PtSlab::upToGrossMonthly,
                Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder())));
        return List.copyOf(copy);
    }

    private static List<TaxSlab> sortedTaxSlabs(List<TaxSlab> slabs) {
        if (slabs == null) {
            return List.of();
        }
        List<TaxSlab> copy = new ArrayList<>(slabs);
        copy.sort(Comparator.comparing(TaxSlab::upToAnnualIncome,
                Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder())));
        return List.copyOf(copy);
    }
}
