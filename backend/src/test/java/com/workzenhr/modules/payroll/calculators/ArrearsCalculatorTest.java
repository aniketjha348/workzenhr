package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Arrears calculator oracles. Every expected value is hand-derived from the
 * shipped FY preset ({@code PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG}:
 * PF 12%/12% on pfWages capped at the 25,000 ceiling (Task 10, C1), ESI
 * 0.75%/3.25% at or under gross 21,000, PT slabs 0/150/200, new-regime TDS
 * with 75,000 standard deduction and the 12,00,000/60,000 section 87A rebate,
 * gratuity 4.81%, statutory bonus 8.33% on min(wage, 7,000)) and, where the
 * engine already has a documented oracle (basic 50,000 -> net 46,800 capped;
 * 15,000+6,000 -> net 18,842), anchored to it. Derivations are spelled out
 * per test so a failure reads as an arithmetic disagreement, not a mystery.
 */
class ArrearsCalculatorTest {

    private static final PayrollRuleConfig CFG = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    // ------------------------------------------------------------------
    // Fixture helpers
    // ------------------------------------------------------------------

    /** Finalized past payslip exactly as computeRun would have produced it (legacy mode). */
    private static PayslipComputation finalizedLegacy(SalaryInput salary, int periodMonth) {
        return PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22).withPeriodMonth(periodMonth));
    }

    private static ArrearsPeriodInput legacyPeriod(int year, int month, SalaryInput revised,
                                                   PayslipComputation finalized) {
        return ArrearsPeriodInput.legacy(year, month, LocalDate.of(year, month, 1), finalized, revised, CFG, 22, bd(22));
    }

    private static ArrearsResult.ComponentDelta component(ArrearsResult.PeriodLine line, String key) {
        return line.componentDeltas().stream()
                .filter(d -> d.key().equals(key))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no component delta for " + key + " in " + line.componentDeltas()));
    }

    private static List<TemplateComponentLineLike> templateFixture() {
        return List.of(
                new TemplateComponentLineLike("BASIC", "EARNING", true, true, true, true, "PERCENT_OF_BASIC", bd(100)),
                new TemplateComponentLineLike("HRA", "EARNING", true, false, true, false, "PERCENT_OF_BASIC", bd(40)),
                new TemplateComponentLineLike("OTHER_ALLOWANCES", "EARNING", true, false, true, true, "FIXED", bd(10000)),
                new TemplateComponentLineLike("VARIABLE_PAY", "EARNING", true, false, true, false, "FIXED", bd(5000)),
                new TemplateComponentLineLike("CANTEEN", "DEDUCTION", false, false, false, false, "FIXED", bd(3000)));
    }

    // ------------------------------------------------------------------
    // Core revision delta (task oracle: basic 50000 -> 55000, one past month)
    // ------------------------------------------------------------------

    @Test
    void basicRevision50000To55000OnePastMonth() {
        // Task 10 (C1): finalized gross 50000, pfWages capped 25,000 → PF
        // 12% × 25,000 = 3000, PT 200, TDS 0 (87A), net 46800. Revised 55000
        // is capped the same way (PF also 3000), so the PF delta is 0.
        PayslipComputation finalized = finalizedLegacy(sal(50000), 9);
        assertMoney(46800, finalized.net());

        ArrearsResult result = ArrearsCalculator.forPeriod(legacyPeriod(2026, 9, sal(55000), finalized));

        assertTrue(result.hasArrears());
        assertFalse(result.isRecovery());
        assertEquals(1, result.lines().size());
        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertTrue(line.applied());
        assertEquals(ArrearsResult.SkipReason.NONE, line.skipReason());
        assertEquals(ArrearsResult.PeriodKind.REVISION, line.kind());
        // Revised: gross 55000, PF 3000 (capped), PT 200, TDS 0, net 51800.
        assertMoney(51800, line.revisedPayslip().net());
        assertMoney(5000, line.deltaBasic());
        assertMoney(5000, line.deltaGross());
        assertMoney(0, line.deltaPfEmployee()); // both sides capped at 25,000
        assertMoney(0, line.deltaEmployerPf());
        assertMoney(0, line.deltaPfWages());
        assertMoney(0, line.deltaEpsWages()); // EPS diversion capped on both sides
        assertMoney(0, line.deltaEdli());
        assertMoney(0, line.deltaTds());
        assertMoney(0, line.deltaProfessionalTax());
        assertMoney(0, line.deltaTotalDeductions());
        assertMoney(5000, line.deltaNet());
        assertMoney(5000, line.deltaNetBeforeTds());
        // Gratuity: 50000 x 4.81% = 2405; 55000 x 4.81% = 2645.5 -> round 2646.
        assertMoney(241, line.deltaGratuityProvision());
        // Employer cost delta = 5000 gross + 0 employer PF + 241 gratuity.
        assertMoney(5241, line.deltaEmployerCost());
        // Totals mirror the single line; legacy buckets appear as components.
        assertMoney(5000, result.deltaGross());
        assertMoney(5000, result.deltaNet());
        assertMoney(5000, component(line, "BASIC").deltaAmount());
        assertMoney(50000, component(line, "BASIC").finalizedAmount());
        assertMoney(55000, component(line, "BASIC").revisedAmount());
        assertMoney(0, component(line, "HRA").deltaAmount());
        assertEquals(1, result.payoutComponentDeltas().size());
        assertMoney(5000, result.payoutComponentDeltas().get(0).deltaAmount());
        // The finalized snapshot is untouched (immutable history principle).
        assertMoney(46800, line.finalizedPayslip().net());
        assertMoney(50000, line.finalizedPayslip().gross());
    }

    @Test
    void identicalStructureYieldsZeroDelta() {
        PayslipComputation finalized = finalizedLegacy(sal(50000, 20000, 10000, 5000), 9);
        ArrearsResult result = ArrearsCalculator.forPeriod(
                legacyPeriod(2026, 9, sal(50000, 20000, 10000, 5000), finalized));
        assertFalse(result.hasArrears());
        assertMoney(0, result.deltaGross());
        assertMoney(0, result.deltaPfEmployee());
        assertMoney(0, result.deltaTds());
        assertMoney(0, result.deltaNet());
        assertMoney(0, result.deltaEmployerCost());
    }

    @Test
    void revisionEffectiveAfterPeriodStartIsSkippedZero() {
        // computeRun picks the newest structure effective on/before the
        // period start; a revision effective 2026-09-15 therefore never
        // governed September, so September owes no arrears for it.
        PayslipComputation finalized = finalizedLegacy(sal(50000), 9);
        ArrearsPeriodInput period = ArrearsPeriodInput.legacy(2026, 9, LocalDate.of(2026, 9, 15),
                finalized, sal(55000), CFG, 22, bd(22));

        ArrearsResult result = ArrearsCalculator.forPeriod(period);

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertFalse(line.applied());
        assertEquals(ArrearsResult.SkipReason.EFFECTIVE_AFTER_PERIOD_START, line.skipReason());
        assertMoney(0, line.deltaGross());
        assertMoney(0, line.deltaNet());
        assertMoney(50000, line.revisedPayslip().gross());
        assertFalse(result.hasArrears());
    }

    @Test
    void negativeRevisionIsExplicitRecovery() {
        // Reverse of the 50000 -> 55000 case: finalized at the higher salary.
        // Task 10 (C1): both grosses cap pfWages at 25,000 (PF 3,000), so the
        // recovery is the full gross delta: net 51800 → delta −5000, PF delta 0.
        PayslipComputation finalized = finalizedLegacy(sal(55000), 9);
        assertMoney(51800, finalized.net());

        ArrearsResult result = ArrearsCalculator.forPeriod(legacyPeriod(2026, 9, sal(50000), finalized));

        assertTrue(result.isRecovery());
        assertTrue(result.lines().get(0).isRecovery());
        assertMoney(-5000, result.deltaBasic());
        assertMoney(-5000, result.deltaGross());
        assertMoney(0, result.deltaPfEmployee());
        assertMoney(-5000, result.deltaNet());
        // Gratuity 2646 -> 2405.
        assertMoney(-241, result.deltaGratuityProvision());
    }

    @Test
    void esiCliffCrossingFlowsThroughEngine() {
        // Finalized oracle (existing engine test): gross 21000, ESI
        // ceil(21000 x 0.75%) = 158, PF 1800, PT 200, net 18842.
        PayslipComputation finalized = finalizedLegacy(sal(15000, 6000, 0, 0), 9);
        assertMoney(18842, finalized.net());
        assertMoney(158, finalized.esiEmployee());

        // HRA +1000 lifts gross to 22000, one rupee over the ESI threshold:
        // ESI disappears entirely (engine cliff, not calculator logic).
        ArrearsResult result = ArrearsCalculator.forPeriod(
                legacyPeriod(2026, 9, sal(15000, 7000, 0, 0), finalized));

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertMoney(1000, line.deltaGross());
        assertMoney(1000, line.deltaHra());
        assertMoney(0, line.deltaPfEmployee()); // basic unchanged
        assertMoney(-158, line.deltaEsiEmployee());
        assertMoney(-683, line.deltaEmployerEsi());
        assertMoney(-21000, line.deltaEsiWages());
        assertMoney(0, line.deltaGratuityProvision()); // basic unchanged
        assertMoney(0, line.deltaStatutoryBonus()); // bonus wage = basic+other = 15000 both sides
        // Revised net 20000 (22000 - 1800 PF - 200 PT); delta = 20000 - 18842.
        assertMoney(20000, line.revisedPayslip().net());
        assertMoney(1158, line.deltaNet());
        // Employer cost: +1000 gross - 683 employer ESI = +317.
        assertMoney(317, line.deltaEmployerCost());
    }

    @Test
    void tdsDeltaHandOracleAboveRebateLimit() {
        // Basic 125000/mo: annual 1500000, taxable 1425000 (75k std).
        // Slab: 20000 (4-8L @5%) + 40000 (8-12L @10%) + 33750 (12-14.25L @15%)
        // = 93750; taxable > 1200000 so no rebate; x1.04 cess /12 = 8125.
        // Basic 150000/mo: annual 1800000, taxable 1725000; slab
        // 20000 + 40000 + 60000 (12-16L @15%) + 25000 (16-17.25L @20%) = 145000;
        // x1.04 /12 = 12567. Delta TDS = 12567 - 8125 = 4442.
        PayslipComputation finalized = finalizedLegacy(sal(125000), 9);
        assertMoney(8125, finalized.tds());
        // Task 10 (C1): PF capped 12% × 25,000 = 3,000 (was 15,000 uncapped).
        assertMoney(113675, finalized.net()); // 125000 - 3000 PF - 8125 TDS - 200 PT

        ArrearsResult result = ArrearsCalculator.forPeriod(legacyPeriod(2026, 9, sal(150000), finalized));

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertMoney(12567, line.revisedPayslip().tds());
        assertMoney(25000, line.deltaGross());
        // Both sides capped at 25,000 → PF delta 0 (was 3,000 at full wage).
        assertMoney(0, line.deltaPfEmployee());
        assertMoney(4442, line.deltaTds());
        assertMoney(20558, line.deltaNet()); // 25000 - 0 - 4442
        // Decomposition exposed for the integrator's tax-treatment decision.
        assertMoney(25000, line.deltaNetBeforeTds()); // 25000 - 0
        // Gratuity: 125000 x 4.81% = 6012.5 -> 6013; 150000 x 4.81% = 7215.
        assertMoney(1202, line.deltaGratuityProvision());
    }

    @Test
    void fractionalPaidDaysProrateTheDelta() {
        // Half month (13 of 26 working days): the revision delta is the
        // prorated half, through the engine's per-line rounding.
        // Old basic 40000 -> 20000 (PF 2400, ESI ceil(20000 x .75%) = 150,
        // PT 200, net 17250). New basic 44000 -> 22000 (PF 2640, ESI 0 over
        // threshold, PT 200, net 19160).
        PayslipComputation finalized = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(40000), CFG, 26, bd(13)).withPeriodMonth(9));
        assertMoney(17250, finalized.net());

        ArrearsPeriodInput period = ArrearsPeriodInput.legacy(2026, 9, LocalDate.of(2026, 9, 1),
                finalized, sal(44000), CFG, 26, bd(13));
        ArrearsResult result = ArrearsCalculator.forPeriod(period);

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertMoney(19160, line.revisedPayslip().net());
        assertMoney(2000, line.deltaBasic()); // half of the 4000 full-month delta
        assertMoney(2000, line.deltaGross());
        assertMoney(240, line.deltaPfEmployee());
        assertMoney(-150, line.deltaEsiEmployee());
        assertMoney(1910, line.deltaNet());
        // Gratuity: 20000 x 4.81% = 962 -> 22000 x 4.81% = 1058.2 -> 1058.
        assertMoney(96, line.deltaGratuityProvision());
    }

    @Test
    void februaryPeriodUsesPastMonthForPt() {
        // February PT: top slab amount replaced by the february amount (300).
        // Old gross 14000 -> PT 150 (mid slab, February keeps mid rate);
        // revised gross 16000 -> PT 300. If the calculator passed any month
        // other than the past period month, delta PT would read 50, not 150.
        PayrollRuleConfig febCfg = CFG.withProfessionalTax(new ProfessionalTaxConfig(true,
                List.of(new PtSlab(bd(12000), bd(0)), new PtSlab(bd(15000), bd(150)),
                        new PtSlab(bd(999999999), bd(200))),
                bd(300), null));
        PayslipComputation finalized = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(14000), febCfg, 22, 22).withPeriodMonth(2));
        assertMoney(150, finalized.professionalTax());

        ArrearsPeriodInput period = ArrearsPeriodInput.legacy(2026, 2, LocalDate.of(2026, 2, 1),
                finalized, sal(16000), febCfg, 22, bd(22));
        ArrearsResult result = ArrearsCalculator.forPeriod(period);

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertMoney(300, line.revisedPayslip().professionalTax());
        assertMoney(150, line.deltaProfessionalTax());
        assertMoney(240, line.deltaPfEmployee()); // 12% of 2000
        assertMoney(15, line.deltaEsiEmployee()); // ceil(16000*.75%)=120 - ceil(14000*.75%)=105
        // Revised net 13660 (16000 - 1920 - 120 - 300); old 12065.
        assertMoney(1595, line.deltaNet());
    }

    // ------------------------------------------------------------------
    // Component-template mode (SalaryComponents reuse + baseline split)
    // ------------------------------------------------------------------

    @Test
    void templateRevisionWithDeductionLineAndLoanBaseline() {
        List<TemplateComponentLineLike> template = templateFixture();
        SalaryInput oldSalary = sal(40000);
        List<PayrollComponentLine> oldLines = SalaryComponents.componentLinesFromTemplate(template, oldSalary, null);
        // Old evaluated lines: BASIC 40000 (100% of basic), HRA 16000 (40%),
        // OTHER 10000, VARIABLE 5000, CANTEEN deduction 3000. Gross 71000,
        // PF capped 12% × 25,000 = 3000 (Task 10, C1; was 4800 uncapped),
        // PT 200, TDS 0 (rebate), other = 2000 loan + 3000 canteen → net 62800.
        PayslipComputation finalized = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(oldSalary, CFG, 22, 22)
                        .withPeriodMonth(9)
                        .withComponents(oldLines)
                        .withOtherDeductions(bd(2000)));
        assertMoney(71000, finalized.gross());
        assertMoney(5000, finalized.otherDeductions());
        assertMoney(62800, finalized.net());

        ArrearsPeriodInput period = ArrearsPeriodInput.templated(2026, 9, LocalDate.of(2026, 9, 1),
                finalized, oldLines, sal(50000), template, null, CFG, 22, bd(22));
        ArrearsResult result = ArrearsCalculator.forPeriod(period);

        ArrearsResult.PeriodLine line = result.lines().get(0);
        // Revised: BASIC 50000, HRA 20000, gross 85000, PF 3000 (capped both sides).
        assertMoney(85000, line.revisedPayslip().gross());
        assertMoney(14000, line.deltaGross());
        assertMoney(10000, line.deltaBasic());
        assertMoney(4000, line.deltaHra());
        assertMoney(0, line.deltaPfEmployee());
        // Baseline derivation proof: revised otherDeductions must be the
        // derived 2000 loan baseline + 3000 canteen = 5000, so the loan
        // cancels and delta other is 0 (a naive pass-through of the
        // finalized 5000 would double-count the canteen line).
        assertMoney(5000, line.revisedPayslip().otherDeductions());
        assertMoney(0, line.deltaOtherDeductions());
        assertMoney(14000, line.deltaNet()); // 14000 gross − 0 PF delta
        assertMoney(481, line.deltaGratuityProvision()); // 2405 - 1924
        assertMoney(10000, component(line, "BASIC").deltaAmount());
        assertMoney(4000, component(line, "HRA").deltaAmount());
        assertEquals("DEDUCTION", component(line, "CANTEEN").category());
        assertMoney(0, component(line, "CANTEEN").deltaAmount());
        assertMoney(3000, component(line, "CANTEEN").finalizedAmount());
    }

    @Test
    void componentModeWithoutFinalizedLinesOrBaselineFailsLoud() {
        PayslipComputation finalized = finalizedLegacy(sal(40000), 9);
        ArrearsPeriodInput period = ArrearsPeriodInput.templated(2026, 9, LocalDate.of(2026, 9, 1),
                finalized, null, sal(50000), templateFixture(), null, CFG, 22, bd(22));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ArrearsCalculator.forPeriod(period));
        assertTrue(ex.getMessage().contains("baselineOtherDeductions"));
    }

    // ------------------------------------------------------------------
    // Multi-period aggregation
    // ------------------------------------------------------------------

    @Test
    void multiPeriodAggregateWithOneSkippedPeriod() {
        ArrearsPeriodInput sep = legacyPeriod(2026, 9, sal(55000), finalizedLegacy(sal(50000), 9));
        ArrearsPeriodInput oct = legacyPeriod(2026, 10, sal(55000), finalizedLegacy(sal(50000), 10));
        // Revision effective December does not govern November.
        ArrearsPeriodInput nov = ArrearsPeriodInput.legacy(2026, 11, LocalDate.of(2026, 12, 1),
                finalizedLegacy(sal(50000), 11), sal(55000), CFG, 22, bd(22));

        ArrearsResult result = ArrearsCalculator.compute(
                new ArrearsInput("emp-1", 2026, 12, List.of(sep, oct, nov)));

        assertEquals("emp-1", result.employeeId());
        assertEquals(2026, result.payoutYear());
        assertEquals(12, result.payoutMonth());
        assertEquals(3, result.lines().size());
        assertTrue(result.lines().get(0).applied());
        assertTrue(result.lines().get(1).applied());
        assertFalse(result.lines().get(2).applied());
        // Two months of the 50000 -> 55000 oracle. Task 10 (C1): PF capped at
        // 25,000 on both sides of each month → PF delta 0, net delta = gross.
        assertMoney(10000, result.deltaGross());
        assertMoney(0, result.deltaPfEmployee());
        assertMoney(10000, result.deltaNet());
        assertEquals(1, result.payoutComponentDeltas().size());
        assertMoney(10000, result.payoutComponentDeltas().get(0).deltaAmount());
    }

    @Test
    void emptyPeriodsYieldZeroResult() {
        ArrearsResult result = ArrearsCalculator.compute(ArrearsInput.empty("emp-1", 2026, 12));
        assertTrue(result.lines().isEmpty());
        assertFalse(result.hasArrears());
        assertMoney(0, result.deltaNet());
    }

    // ------------------------------------------------------------------
    // New-joinee arrears
    // ------------------------------------------------------------------

    @Test
    void newJoineeMidMonthHandOracle() {
        // Joined 2026-09-15, worked 12 of 26 working days, basic 26000.
        // Engine: gross 26000 x 12/26 = 12000, PF 1440, ESI ceil(12000 x
        // .75%) = 90, PT 0 (nil slab at 12000), TDS 0, net 10470.
        // Days before joining are not LOP (payable window = paid days).
        NewJoineeArrearsInput input = NewJoineeArrearsInput.legacy("emp-2", 2026, 9,
                LocalDate.of(2026, 9, 15), sal(26000), CFG, 26, bd(12));

        ArrearsResult result = ArrearsCalculator.newJoineeArrears(input);

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertEquals(ArrearsResult.PeriodKind.NEW_JOINEE, line.kind());
        assertTrue(line.applied());
        assertMoney(0, line.finalizedPayslip().gross());
        assertMoney(12000, line.revisedPayslip().gross());
        assertEquals(0, BigDecimal.ZERO.compareTo(line.revisedPayslip().lopDays()));
        assertMoney(12000, line.deltaBasic());
        assertMoney(12000, line.deltaGross());
        assertMoney(1440, line.deltaPfEmployee());
        assertMoney(90, line.deltaEsiEmployee());
        assertMoney(0, line.deltaProfessionalTax());
        assertMoney(10470, line.deltaNet());
        assertMoney(10470, result.deltaNet());
        // Gratuity 12000 x 4.81% = 577.2 -> 577; EDLI 0.5% of 12000 = 60;
        // employer ESI ceil(12000 x 3.25%) = 390;
        // employer cost delta = 12000 + 1440 employer PF + 390 employer ESI + 60 + 577.
        assertMoney(577, line.deltaGratuityProvision());
        assertMoney(14467, line.deltaEmployerCost());
        assertMoney(12000, component(line, "BASIC").deltaAmount());
    }

    @Test
    void newJoineeLopSinceJoiningSurfacesAsLop() {
        // Payable window since joining = 12 working days, of which 2 were
        // LOP: paid 10 -> gross 26000 x 10/26 = 10000, PF 1200,
        // ESI ceil(10000 x .75%) = 75, net 8725, lopDays 2.
        NewJoineeArrearsInput input = NewJoineeArrearsInput.legacy("emp-2", 2026, 9,
                LocalDate.of(2026, 9, 15), sal(26000), CFG, 26, bd(10))
                .withPayableDays(bd(12));

        ArrearsResult result = ArrearsCalculator.newJoineeArrears(input);

        ArrearsResult.PeriodLine line = result.lines().get(0);
        assertMoney(10000, line.revisedPayslip().gross());
        assertEquals(0, new BigDecimal("2").compareTo(line.revisedPayslip().lopDays()));
        assertMoney(8725, line.deltaNet());
    }

    @Test
    void newJoineeValidationFailsLoud() {
        // Joining date outside the missed month.
        NewJoineeArrearsInput outside = NewJoineeArrearsInput.legacy("emp-2", 2026, 9,
                LocalDate.of(2026, 10, 1), sal(26000), CFG, 26, bd(12));
        assertThrows(IllegalArgumentException.class, () -> ArrearsCalculator.newJoineeArrears(outside));

        // Paid days beyond the month's working days.
        NewJoineeArrearsInput overPaid = NewJoineeArrearsInput.legacy("emp-2", 2026, 9,
                LocalDate.of(2026, 9, 15), sal(26000), CFG, 26, bd(27));
        assertThrows(IllegalArgumentException.class, () -> ArrearsCalculator.newJoineeArrears(overPaid));

        // Revision period with paid days beyond working days.
        ArrearsPeriodInput badPeriod = ArrearsPeriodInput.legacy(2026, 9, LocalDate.of(2026, 9, 1),
                finalizedLegacy(sal(50000), 9), sal(55000), CFG, 22, bd(23));
        assertThrows(IllegalArgumentException.class, () -> ArrearsCalculator.forPeriod(badPeriod));
    }

    // ------------------------------------------------------------------
    // Immutability of inputs
    // ------------------------------------------------------------------

    @Test
    void inputsAreNotMutatedAndListsAreCopied() {
        List<TemplateComponentLineLike> template = new ArrayList<>(templateFixture());
        SalaryInput oldSalary = sal(40000);
        List<PayrollComponentLine> oldLines = new ArrayList<>(
                SalaryComponents.componentLinesFromTemplate(templateFixture(), oldSalary, null));
        PayslipComputation finalized = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(oldSalary, CFG, 22, 22)
                        .withPeriodMonth(9)
                        .withComponents(oldLines)
                        .withOtherDeductions(bd(2000)));

        ArrearsPeriodInput period = ArrearsPeriodInput.templated(2026, 9, LocalDate.of(2026, 9, 1),
                finalized, oldLines, sal(50000), template, null, CFG, 22, bd(22));
        // Mutating the caller's lists after construction must not leak in.
        template.clear();
        oldLines.clear();

        ArrearsResult result = ArrearsCalculator.forPeriod(period);
        assertMoney(14000, result.deltaGross());
        assertMoney(0, result.deltaOtherDeductions());
        // Task 10 (C1): finalized net 62800 (PF capped 3,000, was 61,000 uncapped).
        assertMoney(62800, finalized.net());

        List<ArrearsPeriodInput> periods = new ArrayList<>(List.of(period));
        ArrearsInput aggregate = new ArrearsInput("emp-1", 2026, 10, periods);
        periods.clear();
        assertEquals(1, ArrearsCalculator.compute(aggregate).lines().size());
    }
}
