package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * Contractor TDS oracles (Zoho Y14: auto-TDS under the Income-tax Act 2025
 * renumbering, old §194J — §393/194J: 2% Technical / 10% Professional, None
 * at or below ₹50,000/yr). Threshold semantics chosen for this slice (see
 * {@link ContractorTdsCalculator}): annualized pay (monthly gross × 12) at
 * or below ₹50,000 is exempt regardless of section or override; above it the
 * flat rate applies to the FULL monthly gross (no excess-only taxation).
 */
class ContractorTdsCalculatorTest {

    private static ContractorPayComputation compute(String gross, ContractorTdsSection section) {
        return ContractorTdsCalculator.compute(
                ContractorPayInput.of(bd(gross), section, null, false, false));
    }

    private static ContractorPayComputation compute(String gross, ContractorTdsSection section,
                                                    String overrideRate, boolean epf, boolean esi,
                                                    PayrollRuleConfig config) {
        return ContractorTdsCalculator.compute(new ContractorPayInput(
                bd(gross), section, overrideRate == null ? null : bd(overrideRate), epf, esi, config));
    }

    // --- §194J flat rates ---

    @Test
    void technicalServicesTdsIsTwoPercentOfMonthlyGross() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.TECHNICAL_194J);
        assertMoney("2000", c.tds());
        assertEquals(0, bd("0.02").compareTo(c.tdsRateApplied()));
        assertFalse(c.thresholdExempt());
        assertMoney("98000", c.net());
    }

    @Test
    void professionalServicesTdsIsTenPercentOfMonthlyGross() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.PROFESSIONAL_194J);
        assertMoney("10000", c.tds());
        assertMoney("90000", c.net());
    }

    @Test
    void noneSectionNeverDeductsTds() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.NONE);
        assertMoney("0", c.tds());
        assertMoney("100000", c.net());
    }

    @Test
    void nullSectionIsTreatedAsNone() {
        assertMoney("0", compute("100000", null).tds());
    }

    // --- ₹50,000/yr threshold (annualized monthly gross x 12) ---

    @Test
    void annualizedPayAtOrBelowFiftyThousandIsExemptRegardlessOfSection() {
        // 4,000 x 12 = 48,000 <= 50,000 -> no TDS even for Professional.
        ContractorPayComputation c = compute("4000", ContractorTdsSection.PROFESSIONAL_194J);
        assertMoney("0", c.tds());
        assertTrue(c.thresholdExempt());
        assertMoney("48000", c.annualizedGross());
    }

    @Test
    void annualizedPayJustAboveFiftyThousandTaxesFullMonthlyGrossNotJustExcess() {
        // 4,167 x 12 = 50,004 > 50,000 -> 10% on the full 4,167 (round -> 417).
        ContractorPayComputation c = compute("4167", ContractorTdsSection.PROFESSIONAL_194J);
        assertMoney("50004", c.annualizedGross());
        assertFalse(c.thresholdExempt());
        assertMoney("417", c.tds());
    }

    @Test
    void overrideDoesNotResurrectTdsBelowThreshold() {
        ContractorPayComputation c = compute("4000", ContractorTdsSection.TECHNICAL_194J, "0.05", false, false, null);
        assertMoney("0", c.tds());
        assertTrue(c.thresholdExempt());
    }

    // --- override rate ---

    @Test
    void overrideRateWinsOverSectionRateAboveThreshold() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.TECHNICAL_194J, "0.05", false, false, null);
        assertMoney("5000", c.tds());
        assertEquals(0, bd("0.05").compareTo(c.tdsRateApplied()));
    }

    @Test
    void overrideIsIgnoredWhenSectionIsNone() {
        // NONE is an explicit opt-out; an override only refines a live section.
        ContractorPayComputation c = compute("100000", ContractorTdsSection.NONE, "0.05", false, false, null);
        assertMoney("0", c.tds());
    }

    // --- rounding mirrors the engine (TDS/PF whole-rupee, ESI ceil) ---

    @Test
    void tdsRoundsToWholeRupeesLikeEngine() {
        // 33,333 x 2% = 666.66 -> 667.
        assertMoney("667", compute("33333", ContractorTdsSection.TECHNICAL_194J).tds());
    }

    @Test
    void pfRoundsToWholeRupeesAndEsiRoundsUp() {
        ContractorPayComputation c = compute("10001", ContractorTdsSection.NONE, null, true, true, null);
        // PF 12% of 10,001 = 1,200.12 -> 1,200 (whole-rupee round, engine style).
        assertMoney("1200", c.pfEmployee());
        // ESI 0.75% of 10,001 = 75.0075 -> 76 (ceil, Rule 19(1) style).
        assertMoney("76", c.esiEmployee());
        // Employer ESI 3.25% = 325.0325 -> 326.
        assertMoney("326", c.employerEsi());
    }

    // --- optional EPF/ESI from the existing vendor presets (no duplicated rates) ---

    @Test
    void epfEnabledUsesPresetRatesWithPfWagesCappedAtPresetCeiling() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.NONE, null, true, false,
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG);
        // Task 10 (C1): contractor EPF mirrors the employee engine — pfWages
        // capped at the preset ceiling ₹25,000, shares 12% × 25,000 = 3,000;
        // EPS wages = capped wage, EDLI 0.5% × 25,000 = 125.
        assertMoney("3000", c.pfEmployee());
        assertMoney("3000", c.employerPf());
        assertMoney("25000", c.pfWages());
        assertMoney("25000", c.epsWages());
        assertMoney("125", c.edli()); // 25,000 x 0.5%
    }

    @Test
    void epfPresetIsPeriodAwareForPreOctober2026Periods() {
        // Sep-2026 period start -> ₹15,000 ceiling preset (period-aware normalize).
        PayrollRuleConfig config = PayrollEngineConfig.normalizeRuleConfig(
                PayrollRuleConfig.empty(), LocalDate.of(2026, 9, 1));
        ContractorPayComputation c = compute("100000", ContractorTdsSection.NONE, null, true, false, config);
        assertMoney("15000", c.epsWages());
        assertMoney("75", c.edli());
    }

    @Test
    void epfDisabledDeductsNothing() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.NONE, null, false, false, null);
        assertMoney("0", c.pfEmployee());
        assertMoney("0", c.employerPf());
        assertMoney("0", c.pfWages());
        assertMoney("0", c.epsWages());
    }

    @Test
    void esiEnabledUsesPresetThresholdAndRates() {
        ContractorPayComputation eligible = compute("20000", ContractorTdsSection.NONE, null, false, true, null);
        assertMoney("150", eligible.esiEmployee()); // 0.75% preset
        assertMoney("650", eligible.employerEsi()); // 3.25% preset

        // Preset threshold ₹21,000: at the threshold still eligible, above it not.
        assertMoney("158", compute("21000", ContractorTdsSection.NONE, null, false, true, null).esiEmployee());
        ContractorPayComputation above = compute("21001", ContractorTdsSection.NONE, null, false, true, null);
        assertMoney("0", above.esiEmployee());
        assertMoney("0", above.esiWages());
    }

    @Test
    void esiDisabledDeductsNothingEvenBelowThreshold() {
        ContractorPayComputation c = compute("10000", ContractorTdsSection.NONE, null, false, false, null);
        assertMoney("0", c.esiEmployee());
        assertMoney("0", c.employerEsi());
    }

    // --- net composition ---

    @Test
    void netIsGrossMinusTdsPfAndEsiOnly() {
        ContractorPayComputation c = compute("100000", ContractorTdsSection.TECHNICAL_194J, null, true, true, null);
        // ESI not eligible at 100,000; deductions = TDS 2,000 + PF 3,000
        // (12% of capped ₹25,000 wage, Task 10 C1) = 5,000; net 95,000.
        assertMoney("5000", c.totalDeductions());
        assertMoney("95000", c.net());
        assertEquals(0, c.gross().subtract(c.totalDeductions()).compareTo(c.net()));
    }

    @Test
    void nullOrNegativeGrossComputesZero() {
        ContractorPayComputation c = ContractorTdsCalculator.compute(
                ContractorPayInput.of(null, ContractorTdsSection.TECHNICAL_194J, null, true, true));
        assertMoney("0", c.gross());
        assertMoney("0", c.tds());
        assertMoney("0", c.net());
        assertMoney("0", c.pfEmployee());
    }
}
