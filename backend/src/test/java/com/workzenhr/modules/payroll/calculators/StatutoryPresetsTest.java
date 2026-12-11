package com.workzenhr.modules.payroll.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Preset-data tests. Oracle sources: {@code statutory-presets-fy.ts} /
 * {@code statutory-presets-pt.ts} / {@code statutory-presets-lwf.ts} data
 * transcribed 1:1 (expected values below are read directly from those TS
 * tables), plus the LWF-empty cases from {@code payroll-lwf.test.ts}
 * ("LWF presets ship EMPTY") and the {@code ptForPreset} cases from
 * {@code payroll-pt-february.test.ts}.
 */
class StatutoryPresetsTest {

    // --- FY presets (statutory-presets-fy.ts) ---

    @Test
    void fyPresetsExistInOrder2024_25To2026_27() {
        assertEquals(List.of("2024-25", "2025-26", "2026-27"),
                StatutoryPresetsFy.FY_STATUTORY_PRESETS.stream().map(FyStatutoryPreset::financialYear).toList());
    }

    @Test
    void fy2024_25PresetHasTranscribedSlabsAndRebate() {
        // TS statutory-presets-fy.ts FY2024-25 tds: slabs 3/7/10/12/15L,
        // rebate limit 700000 max 25000, standard deduction 75000, cess 0.04.
        FyStatutoryPreset p = StatutoryPresetsFy.presetForFinancialYear("2024-25").orElseThrow();
        assertEquals(0, CalculatorAssertions.bd(300000).compareTo(p.tds().slabs().get(0).upToAnnualIncome()));
        assertEquals(0, CalculatorAssertions.bd("0").compareTo(p.tds().slabs().get(0).rate()));
        assertEquals(0, CalculatorAssertions.bd(700000).compareTo(p.tds().slabs().get(1).upToAnnualIncome()));
        assertEquals(0, CalculatorAssertions.bd("0.05").compareTo(p.tds().slabs().get(1).rate()));
        assertEquals(6, p.tds().slabs().size());
        CalculatorAssertions.assertMoney(75000, p.tds().standardDeductionAnnual());
        CalculatorAssertions.assertMoney("0.04", p.tds().cessRate());
        CalculatorAssertions.assertMoney(700000, p.tds().rebateLimitAnnual());
        CalculatorAssertions.assertMoney(25000, p.tds().rebateMaxAmount());
        // OLD-regime spread is present in every FY preset (TS OLD_REGIME_PRESET).
        CalculatorAssertions.assertMoney(500000, p.tds().oldRebateLimitAnnual());
        CalculatorAssertions.assertMoney(12500, p.tds().oldRebateMaxAmount());
        CalculatorAssertions.assertMoney(50000, p.tds().oldStandardDeductionAnnual());
        // Shared PF/ESI presets (TS PF_PRESET/ESI_PRESET).
        CalculatorAssertions.assertMoney("0.12", p.pf().employeeRate());
        CalculatorAssertions.assertMoney(15000, p.pf().wageCeilingMonthly());
        CalculatorAssertions.assertMoney("0.0075", p.esi().employeeRate());
        CalculatorAssertions.assertMoney(21000, p.esi().grossThresholdMonthly());
    }

    @Test
    void fy2025_26And2026_27PresetsCarryIdenticalTdsFiguresButPfCeilingMoves() {
        // TS: FY2026-27 source note states the TDS figures are identical to
        // FY2025-26. The one deliberate divergence is the EPF wage ceiling:
        // ₹15,000 (FY 2025-26, historical) → ₹25,000 (FY 2026-27 preset,
        // revision effective 17 Sep 2026).
        FyStatutoryPreset a = StatutoryPresetsFy.presetForFinancialYear("2025-26").orElseThrow();
        FyStatutoryPreset b = StatutoryPresetsFy.presetForFinancialYear("2026-27").orElseThrow();
        assertEquals(7, a.tds().slabs().size());
        assertEquals(a.tds().slabs().size(), b.tds().slabs().size());
        for (int i = 0; i < a.tds().slabs().size(); i++) {
            assertEquals(0, a.tds().slabs().get(i).upToAnnualIncome().compareTo(b.tds().slabs().get(i).upToAnnualIncome()));
            assertEquals(0, a.tds().slabs().get(i).rate().compareTo(b.tds().slabs().get(i).rate()));
        }
        CalculatorAssertions.assertMoney(1200000, a.tds().rebateLimitAnnual());
        CalculatorAssertions.assertMoney(60000, a.tds().rebateMaxAmount());
        CalculatorAssertions.assertMoney(15000, a.pf().wageCeilingMonthly());
        CalculatorAssertions.assertMoney(25000, b.pf().wageCeilingMonthly());
        // Open-ended top band is TS Number.MAX_SAFE_INTEGER = 9007199254740991.
        CalculatorAssertions.assertMoney("9007199254740991",
                a.tds().slabs().get(a.tds().slabs().size() - 1).upToAnnualIncome());
    }

    @Test
    void fy2024_25PresetDisablesRebateMarginalRelief() {
        // Task 10 (H3): 87A marginal relief for new-regime taxpayers above the
        // rebate limit began FY2025-26 (Finance Act 2025). FY2024-25 must NOT
        // cap tax at the excess over ₹7,00,000. FY2025-26/2026-27 keep TRUE.
        assertEquals(Boolean.FALSE,
                StatutoryPresetsFy.presetForFinancialYear("2024-25").orElseThrow()
                        .tds().rebateMarginalRelief());
        assertEquals(Boolean.TRUE,
                StatutoryPresetsFy.presetForFinancialYear("2025-26").orElseThrow()
                        .tds().rebateMarginalRelief());
        assertEquals(Boolean.TRUE,
                StatutoryPresetsFy.presetForFinancialYear("2026-27").orElseThrow()
                        .tds().rebateMarginalRelief());
        // Normalized FY24-25 config must also carry FALSE (preset overlay over
        // the shipped default, whose relief is TRUE, must not resurrect it).
        assertEquals(Boolean.FALSE,
                PayrollEngineConfig.normalizeRuleConfig(PayrollRuleConfig.empty(), "2024-25")
                        .tds().rebateMarginalRelief());
        assertFalse(StatutoryPresetsFy.presetForFinancialYear("2024-25").orElseThrow()
                .tds().rebateMarginalRelief());
    }

    @Test
    void presetForFinancialYearUnknownReturnsEmpty() {
        assertTrue(StatutoryPresetsFy.presetForFinancialYear("1999-00").isEmpty());
        assertTrue(StatutoryPresetsFy.presetForFinancialYear(null).isEmpty());
        assertTrue(StatutoryPresetsFy.presetForFinancialYear("").isEmpty());
    }

    @Test
    void financialYearForDateRespectsMar31Apr1Boundary() {
        // TS financialYearForDate: month >= 4 ? year : year - 1.
        assertEquals("2025-26", StatutoryPresetsFy.financialYearForDate("2026-03-31").orElseThrow());
        assertEquals("2026-27", StatutoryPresetsFy.financialYearForDate("2026-04-01").orElseThrow());
        assertEquals("2026-27", StatutoryPresetsFy.financialYearForDate("2027-01-15").orElseThrow());
        assertTrue(StatutoryPresetsFy.financialYearForDate("2026/04/01").isEmpty());
        assertTrue(StatutoryPresetsFy.financialYearForDate(null).isEmpty());
    }

    // --- PT presets (statutory-presets-pt.ts, payroll-pt-february.test.ts) ---

    @Test
    void ptPresetMetadataTranscribed() {
        assertEquals("2026-12-08", StatutoryPresetsPt.PT_PRESETS_LAST_REVIEWED);
        assertEquals(9999999L, StatutoryPresetsPt.PT_OPEN_ENDED_CAP);
        assertEquals(8, StatutoryPresetsPt.PT_STATE_PRESETS.size());
        assertEquals(List.of("MH", "KA", "GJ", "AP", "TS", "DL", "UP", "HR"),
                StatutoryPresetsPt.PT_STATE_PRESETS.stream().map(PtStatePreset::code).toList());
    }

    @Test
    void presetByCodeFindsMaharashtraAndMissesUnknown() {
        PtStatePreset mh = StatutoryPresetsPt.presetByCode("MH").orElseThrow();
        CalculatorAssertions.assertMoney(300, mh.februaryAmount());
        CalculatorAssertions.assertMoney(2500, mh.annualCap());
        assertTrue(StatutoryPresetsPt.presetByCode("ZZ").isEmpty());
        assertTrue(StatutoryPresetsPt.presetByCode(null).isEmpty());
        assertTrue(StatutoryPresetsPt.presetByCode("").isEmpty());
    }

    @Test
    void ptForPresetFebruaryRulesFromTsTest() {
        // payroll-pt-february.test.ts ptForPreset cases (MH preset).
        PtStatePreset mh = StatutoryPresetsPt.presetByCode("MH").orElseThrow();
        CalculatorAssertions.assertMoney(0, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(5000), 2));
        CalculatorAssertions.assertMoney(175, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(8000), 2));
        CalculatorAssertions.assertMoney(300, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(20000), 2));
        CalculatorAssertions.assertMoney(200, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(20000), 3));
    }

    @Test
    void ptForPresetSlabBoundariesDerivedFromMaharashtraTable() {
        // MH slabs (TS): <=7500 -> 0, <=10000 -> 175, above -> 200.
        PtStatePreset mh = StatutoryPresetsPt.presetByCode("MH").orElseThrow();
        CalculatorAssertions.assertMoney(0, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(7500), 1));
        CalculatorAssertions.assertMoney(175, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(7501), 1));
        CalculatorAssertions.assertMoney(175, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(10000), 1));
        CalculatorAssertions.assertMoney(200, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(10001), 1));
        CalculatorAssertions.assertMoney(0, StatutoryPresetsPt.ptForPreset(mh, CalculatorAssertions.bd(0), 1));
    }

    @Test
    void presetToSlabRowsUsesOpenEndedCap() {
        // TS presetToSlabRows: String(upTo ?? PT_OPEN_ENDED_CAP), String(amount).
        PtStatePreset mh = StatutoryPresetsPt.presetByCode("MH").orElseThrow();
        assertEquals(List.of(
                new StatutoryPresetsPt.PtSlabRow("7500", "0"),
                new StatutoryPresetsPt.PtSlabRow("10000", "175"),
                new StatutoryPresetsPt.PtSlabRow("9999999", "200")),
                StatutoryPresetsPt.presetToSlabRows(mh));
    }

    @Test
    void februaryPtAmountAppliesOnlyToTopBand() {
        // TS februaryPtAmount (statutory-presets-pt.ts): nil stays nil, middle
        // band keeps its rate, top band takes the February amount.
        List<PtSlab> slabs = List.of(
                new PtSlab(CalculatorAssertions.bd(7500), CalculatorAssertions.bd(0)),
                new PtSlab(CalculatorAssertions.bd(10000), CalculatorAssertions.bd(175)),
                new PtSlab(CalculatorAssertions.bd(999999999), CalculatorAssertions.bd(200)));
        CalculatorAssertions.assertMoney(0, StatutoryPresetsPt.februaryPtAmount(
                CalculatorAssertions.bd(0), slabs, CalculatorAssertions.bd(300)));
        CalculatorAssertions.assertMoney(175, StatutoryPresetsPt.februaryPtAmount(
                CalculatorAssertions.bd(175), slabs, CalculatorAssertions.bd(300)));
        CalculatorAssertions.assertMoney(300, StatutoryPresetsPt.februaryPtAmount(
                CalculatorAssertions.bd(200), slabs, CalculatorAssertions.bd(300)));
        // No February amount configured -> slab amount unchanged.
        CalculatorAssertions.assertMoney(200, StatutoryPresetsPt.februaryPtAmount(
                CalculatorAssertions.bd(200), slabs, null));
    }

    // --- LWF presets: intentionally EMPTY (payroll-lwf.test.ts) ---

    @Test
    void lwfPresetsShipEmptyNeedsCaVerification() {
        assertTrue(StatutoryPresetsLwf.LWF_PRESETS.isEmpty());
        assertTrue(StatutoryPresets.lwfPresetForState("MH").isEmpty());
        assertTrue(StatutoryPresetsLwf.lwfPresetForState("KA").isEmpty());
        assertTrue(StatutoryPresetsLwf.lwfPresetForState(null).isEmpty());
    }
}
