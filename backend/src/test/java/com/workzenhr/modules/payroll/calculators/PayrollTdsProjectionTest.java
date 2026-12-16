package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;

import org.junit.jupiter.api.Test;

/**
 * Port of {@code payroll-ytd.test.ts} and {@code payroll-tds-projection.test.ts}:
 * the YTD true-up spreads the remaining annual liability over the remaining
 * months and annualises the HRA/basic/PT bases the same way it annualises
 * gross. Derivation comments are the TS oracle comments, kept verbatim.
 */
class PayrollTdsProjectionTest {

    private static final PayrollRuleConfig CFG = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    // gross 150,000 — above the ₹12L 87A rebate, so TDS is non-zero
    private static final SalaryInput SALARY_150K = sal(60000, 24000, 66000, 0);

    private static java.math.BigDecimal tds150k(YtdContext ytd) {
        ComputePayslipInput input = ComputePayslipInput.of(SALARY_150K, CFG, 22, 22);
        if (ytd != null) {
            input = input.withYtd(ytd);
        }
        return PayrollEngineCore.computePayslip(input).tds();
    }

    @Test
    void matchesFlatEstimateWhenNothingWithheldYet() {
        org.junit.jupiter.api.Assertions.assertEquals(0,
                tds150k(YtdContext.of(bd(0), bd(0), 12)).compareTo(tds150k(null)));
    }

    @Test
    void spreadsRemainingLiabilityOverRemainingMonths() {
        // Projected annual gross = 450,000 + 150,000×9 = 1,800,000
        // taxable 1,725,000 → 145,000 tax → ×1.04 = 150,800; (150,800 − 5,000)/9 = 16,200
        assertMoney(16200, tds150k(YtdContext.of(bd(450000), bd(5000), 9)));
    }

    @Test
    void stopsWithholdingOnceLiabilityCovered() {
        assertMoney(0, tds150k(YtdContext.of(bd(1800000), bd(250000), 1)));
    }

    @Test
    void clampsRemainingMonthsTo1To12() {
        // TS oracle asserts equality with the flat / 1-month results.
        org.junit.jupiter.api.Assertions.assertEquals(0,
                tds150k(YtdContext.of(bd(0), bd(0), 99)).compareTo(tds150k(null)));
        org.junit.jupiter.api.Assertions.assertEquals(0,
                tds150k(YtdContext.of(bd(0), bd(0), 0))
                        .compareTo(tds150k(YtdContext.of(bd(0), bd(0), 1))));
    }

    // --- payroll-tds-projection.test.ts ---

    private static final SalaryInput SALARY = sal(50000, 20000, 15000, 0);

    private static TaxProfileInput oldRegimeProfile() {
        return new TaxProfileInput("OLD", bd(240000), true, bd(0), null,
                null, null, null, bd(0), bd(0), bd(0), null);
    }

    @Test
    void marchTrueUpUsesFullYearBasicHraPtNotOneMonth() {
        // annual gross 1,020,000; annual basic 600,000; HRA exempt 180,000;
        // PT annual 2,400; taxable 787,600; old slab tax 70,020 → ×1.04 = 72,820.8;
        // March TDS = round(72,820.8 − 60,000) = 12,821.
        PayslipComputation c = PayrollEngineCore.computePayslip(ComputePayslipInput.of(SALARY, CFG, 22, 22)
                .withYtd(new YtdContext(bd(935000), bd(60000), 1, bd(2200), bd(550000), bd(220000)))
                .withTaxProfile(oldRegimeProfile()));
        assertMoney(12821, c.tds());
    }

    @Test
    void leaverProjectsHraOnlyUpToExitMonth() {
        // annual gross 850,000; annual basic 500,000; HRA exempt 190,000;
        // PT annual 1,000; taxable 609,000; tax 34,300 → ×1.04 = 35,672;
        // TDS = round(35,672 − 30,000) = 5,672.
        PayslipComputation leaver = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(100000, 40000, 30000, 0), CFG, 22, 22)
                        .withYtd(new YtdContext(bd(680000), bd(30000), 1, bd(800), bd(400000), bd(160000)))
                        .withTaxProfile(oldRegimeProfile()));
        assertMoney(5672, leaver.tds());
    }

    @Test
    void fy2024_25Taxable710kPaysFullSlabTaxNotMarginalReliefCap() {
        // Task 10 (H3) hand derivation (FY24-25 new regime): taxable 710,000 →
        // slab tax (7,10,000−3,00,000)×5% + (7,10,000−7,00,000)×10%
        // = 20,000 + 1,000 = 21,000. No 87A marginal relief in FY24-25 (it
        // began FY2025-26), so tax is NOT capped at the 10,000 excess over the
        // 7,00,000 rebate limit. ×1.04 cess = 21,840/yr → monthly projection
        // 21,840/12 = 1,820 (the buggy relief path gave 867 = 10,000×1.04/12).
        PayrollRuleConfig fy2425 = PayrollEngineConfig.normalizeRuleConfig(
                PayrollRuleConfig.empty(), "2024-25");
        assertMoney(21000, PayrollEngineTax.progressiveTax(bd(710000), fy2425.tds().slabs()));
        // End-to-end: gross 60,000/mo ×12 = 720,000 − 75,000 std + 65,000 other
        // income = 710,000 taxable → monthly TDS 1,820.
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(60000), fy2425, 22, 22)
                        .withTaxProfile(TaxProfileInput.empty("NEW").withOtherIncome(bd(65000))));
        assertMoney(1820, c.tds());
    }

    @Test
    void keepsTwelveMonthProjectionWhenNoYtdContext() {
        PayslipComputation noYtd = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, CFG, 22, 22).withTaxProfile(oldRegimeProfile()));
        PayslipComputation april = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, CFG, 22, 22)
                        .withYtd(new YtdContext(bd(0), bd(0), 12, bd(0), bd(0), bd(0)))
                        .withTaxProfile(oldRegimeProfile()));
        org.junit.jupiter.api.Assertions.assertEquals(0, april.tds().compareTo(noYtd.tds()));
    }
}
