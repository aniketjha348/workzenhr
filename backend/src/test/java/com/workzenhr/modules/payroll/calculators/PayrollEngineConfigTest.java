package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of the {@code normalizeRuleConfig} cases in {@code payroll-engine.test.ts}
 * and {@code payroll-component-registry.test.ts} (wages50 defaults), plus
 * FY-preset fill cases derived by reading {@code payroll-engine-config.ts}
 * lines 104–116 against {@code statutory-presets-fy.ts}.
 */
class PayrollEngineConfigTest {

    private static final PayrollRuleConfig DEFAULT = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    @Test
    void fillsMissingSectionsAndFieldsAndSortsSlabsWithoutMutatingInput() {
        // TS partial: pf missing employerRate + ceiling; PT slabs unsorted.
        PayrollRuleConfig partial = PayrollRuleConfig.empty()
                .withPf(new PfConfig(true, bd("0.12"), null, null))
                .withProfessionalTax(new ProfessionalTaxConfig(true, List.of(
                        new PtSlab(bd(15000), bd(150)),
                        new PtSlab(bd(12000), bd(0))), null, null));
        PayrollRuleConfig n = PayrollEngineConfig.normalizeRuleConfig(partial);
        assertMoney("0.12", n.pf().employerRate());
        // No-FY normalize uses the shipped FY 2026-27 default preset (₹25,000
        // ceiling since the 17 Sep 2026 revision); historical FYs keep ₹15,000.
        assertMoney(25000, n.pf().wageCeilingMonthly());
        assertEquals(DEFAULT.gratuity(), n.gratuity());
        assertEquals(DEFAULT.statutoryBonus(), n.statutoryBonus());
        assertEquals(List.of(bd(12000), bd(15000)),
                n.professionalTax().slabs().stream().map(PtSlab::upToGrossMonthly).toList());
        // Input not mutated (sort operates on a copy).
        assertEquals(0, bd(15000).compareTo(partial.professionalTax().slabs().get(0).upToGrossMonthly()));
    }

    @Test
    void emptyConfigNormalizesToShippedDefaults() {
        // Derived from payroll-engine-config.ts: every section falls back to
        // DEFAULT_PAYROLL_RULE_CONFIG field-by-field when absent.
        PayrollRuleConfig n = PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty());
        assertEquals(DEFAULT.pf(), n.pf());
        assertEquals(DEFAULT.esi(), n.esi());
        assertEquals(DEFAULT.gratuity(), n.gratuity());
        assertEquals(DEFAULT.statutoryBonus(), n.statutoryBonus());
        assertEquals(DEFAULT.professionalTax().slabs().size(), n.professionalTax().slabs().size());
        assertMoney(75000, n.tds().standardDeductionAnnual());
        // Shipped FY 2026-27 default: wages-50% floor ON (Labour Codes).
        assertEquals(new Wages50Config(true), n.wages50());
        assertEquals(new LwfConfig(false, bd(0), bd(0)), n.lwf());
    }

    @Test
    void fy2024_25PresetFillsMissingTdsFields() {
        // Derivation (payroll-engine-config.ts:108-116): with financialYear
        // "2024-25" and an empty stored config, pf/esi come from the preset
        // and tds defaults come from the FY2024-25 preset (slabs to ₹3L nil
        // band, rebate limit ₹7,00,000/max ₹25,000) overlaid on the shipped
        // default; chapterVIACaps is set from the preset.
        PayrollRuleConfig n = PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2024-25");
        assertMoney(300000, n.tds().slabs().get(0).upToAnnualIncome());
        assertMoney(700000, n.tds().rebateLimitAnnual());
        assertMoney(25000, n.tds().rebateMaxAmount());
        assertMoney(15000, n.pf().wageCeilingMonthly());
        assertMoney(150000, n.tds().chapterVIACaps().section80CAggregate());
    }

    @Test
    void storedTdsValuesWinOverFyPreset() {
        // Derivation: TS spread {...preset-filled default, ...config.tds} —
        // a stored slabs list replaces the preset's wholesale.
        List<TaxSlab> storedSlabs = List.of(
                new TaxSlab(bd(100000), bd("0")),
                new TaxSlab(bd("9007199254740991"), bd("0.3")));
        PayrollRuleConfig stored = PayrollRuleConfig.empty()
                .withTds(new TdsConfig(null, null, storedSlabs, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null));
        PayrollRuleConfig n = PayrollEngineConfig.normalizeRuleConfig(stored, "2024-25");
        assertEquals(2, n.tds().slabs().size());
        assertMoney(100000, n.tds().slabs().get(0).upToAnnualIncome());
        // Fields the stored config does not set still come from the preset.
        assertMoney(700000, n.tds().rebateLimitAnnual());
    }

    @Test
    void unknownFinancialYearThrowsInsteadOfSilentlyFallingBack() {
        // An explicit FY with no shipped preset must fail loudly: computing it
        // on the current FY's rates would mis-state PF/ESI/TDS silently.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "1999-00"));
        assertTrue(ex.getMessage().contains("1999-00"));
        assertTrue(ex.getMessage().contains("StatutoryPresetsFy"));
        // A client-facing 400 with a stable code, not an unhandled 500.
        assertEquals(400, ex.status());
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        // A future FY (the real-world case: FY 2027-28 before the Finance Act)
        // is refused the same way, including through the period-aware overload.
        assertThrows(BusinessException.class,
                () -> PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2027-28"));
        BusinessException viaDate = assertThrows(BusinessException.class,
                () -> PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(),
                        LocalDate.of(2027, 4, 1)));
        assertEquals(400, viaDate.status());
        assertTrue(viaDate.getMessage().contains("2027-28"));
        // Null/blank FY is the documented "no FY" case and still uses shipped defaults.
        assertMoney(400000, PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), (String) null)
                .tds().slabs().get(0).upToAnnualIncome());
        assertMoney(400000, PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "  ")
                .tds().slabs().get(0).upToAnnualIncome());
    }

    @Test
    void knownFinancialYearsStillResolveFromPresets() {
        // The guard must not disturb the presets that do ship.
        assertMoney(15000, PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2024-25")
                .pf().wageCeilingMonthly());
        assertMoney(25000, PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2026-27")
                .pf().wageCeilingMonthly());
    }

    @Test
    void wages50DefaultsDisabledAndEnabledPreserved() {
        // Superseded TS parity (wages50 default FALSE): the shipped default is
        // now the FY 2026-27 preset with the Labour-Codes floor ON. Historical
        // FY presets (2025-26 and earlier) still fill FALSE; an explicitly
        // published tenant toggle always wins in either direction.
        assertEquals(new Wages50Config(true), DEFAULT.wages50());
        PayrollRuleConfig filled = PayrollEngineConfig.normalizeRuleConfig(DEFAULT.withWages50(null));
        assertEquals(new Wages50Config(true), filled.wages50());
        PayrollRuleConfig keptOff = PayrollEngineConfig.normalizeRuleConfig(
                DEFAULT.withWages50(new Wages50Config(false)));
        assertEquals(new Wages50Config(false), keptOff.wages50());
        PayrollRuleConfig keptOn = PayrollEngineConfig.normalizeRuleConfig(
                DEFAULT.withWages50(new Wages50Config(true)));
        assertEquals(new Wages50Config(true), keptOn.wages50());
        assertEquals(new Wages50Config(false),
                PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2025-26").wages50());
        assertEquals(new Wages50Config(false),
                PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2024-25").wages50());
        assertEquals(new Wages50Config(true),
                PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2026-27").wages50());
        // Explicit OFF also wins over the FY 2026-27 default.
        assertEquals(new Wages50Config(false),
                PayrollEngineConfig.normalizeRuleConfig(
                        PayrollRuleConfig.empty().withWages50(new Wages50Config(false)), "2026-27").wages50());
    }

    @Test
    void arrearsTdsModeDefaultsPastPeriodWhenAbsent() {
        // Wave BM/T5: absent processing section / absent arrearsTdsMode field
        // normalizes to PAST_PERIOD (Wave W4 behaviour) in every FY preset;
        // the shipped default carries it explicitly.
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD,
                DEFAULT.processing().arrearsTdsMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, PayrollEngineConfig
                .normalizeRuleConfig(PayrollRuleConfig.empty()).processing().arrearsTdsMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, PayrollEngineConfig
                .normalizeRuleConfig(PayrollRuleConfig.empty(), "2026-27").processing().arrearsTdsMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, PayrollEngineConfig
                .normalizeRuleConfig(PayrollRuleConfig.empty(), "2025-26").processing().arrearsTdsMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, PayrollEngineConfig
                .normalizeRuleConfig(PayrollRuleConfig.empty(), "2024-25").processing().arrearsTdsMode());
        // A processing section naming only the divisor still defaults the mode.
        PayrollRuleConfig divisorOnly = PayrollRuleConfig.empty()
                .withProcessing(new PayrollProcessingConfig("FIXED_26", 26, null));
        PayrollRuleConfig n = PayrollEngineConfig.normalizeRuleConfig(divisorOnly);
        assertEquals("FIXED_26", n.processing().lopDivisorMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, n.processing().arrearsTdsMode());
    }

    @Test
    void arrearsTdsModePublishedValueWinsOverDefaults() {
        // Tenant pack value (either mode) always wins over the preset default,
        // in the shipped-default and FY-preset normalizations alike; the
        // sibling divisor fields fill independently around it.
        PayrollRuleConfig payout = PayrollRuleConfig.empty()
                .withProcessing(new PayrollProcessingConfig(null, null,
                        PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH));
        PayrollRuleConfig n = PayrollEngineConfig.normalizeRuleConfig(payout);
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH, n.processing().arrearsTdsMode());
        assertEquals("ACTUAL", n.processing().lopDivisorMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH, PayrollEngineConfig
                .normalizeRuleConfig(payout, "2025-26").processing().arrearsTdsMode());
        PayrollRuleConfig past = PayrollRuleConfig.empty()
                .withProcessing(new PayrollProcessingConfig("ACTUAL", null,
                        PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD));
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, PayrollEngineConfig
                .normalizeRuleConfig(past, "2026-27").processing().arrearsTdsMode());
        // Overlay direction (partial pack section over a preset section).
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH,
                new PayrollProcessingConfig(null, null, PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH)
                        .overlayOn(DEFAULT.processing()).arrearsTdsMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD,
                new PayrollProcessingConfig("FIXED_30", 30, null)
                        .overlayOn(DEFAULT.processing()).arrearsTdsMode());
    }

    @Test
    void arrearsTdsModeParsesFromPublishedPackJson() throws Exception {
        // Tenant pack JSON shape: processing.arrearsTdsMode (Jackson record
        // component), absent in pre-T5 packs (null -> PAST_PERIOD at normalize).
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        PayrollRuleConfig pack = mapper.readValue(
                "{\"processing\":{\"lopDivisorMode\":\"ACTUAL\",\"arrearsTdsMode\":\"PAYOUT_MONTH\"}}",
                PayrollRuleConfig.class);
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAYOUT_MONTH, pack.processing().arrearsTdsMode());
        PayrollRuleConfig legacyPack = mapper.readValue(
                "{\"processing\":{\"lopDivisorMode\":\"FIXED_26\"}}", PayrollRuleConfig.class);
        assertEquals(null, legacyPack.processing().arrearsTdsMode());
        assertEquals(PayrollProcessingConfig.ARREARS_TDS_PAST_PERIOD, PayrollEngineConfig
                .normalizeRuleConfig(legacyPack).processing().arrearsTdsMode());
    }
}
