package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertInvariants;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Port of the {@code computePayslip} describe blocks in
 * {@code payroll-engine.test.ts} (oracle values verbatim, including the
 * TS-side derivation comments). Excluded here and covered in sibling classes:
 * PT February/annual-cap ({@code PayrollPtFebruaryTest}), normalize
 * ({@code PayrollEngineConfigTest}), surcharge/rebate units
 * ({@code PayrollEngineTaxTest}), workingDays/summarize
 * ({@code PayrollEngineSummaryTest}). The 80G test below ports the engine half
 * of the TS case only; its Form 16 half is P2 ({@code form16.ts}) and is
 * deferred — the 80G allowed amount (₹44,380) is asserted via
 * {@code ChapterVIACalculatorTest} instead.
 */
class PayrollEngineCoreTest {

    private static final PayrollRuleConfig CFG = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    private static PayslipComputation compute(SalaryInput salary) {
        return PayrollEngineCore.computePayslip(ComputePayslipInput.of(salary, CFG, 22, 22));
    }

    // --- full month ---

    @Test
    void highEarnerFullMonth() {
        PayslipComputation c = compute(sal(50000, 20000, 10000, 5000));
        assertInvariants(c);
        assertMoney(85000, c.gross());
        // Task 10 (C1): PF wages capped at the ₹25,000 FY2026-27 ceiling (no
        // voluntary higher-wage election exists): 12% × 25,000 = 3,000 each share.
        assertMoney(25000, c.pfWages());
        assertMoney(3000, c.pfEmployee());
        assertMoney(3000, c.employerPf());
        assertMoney(25000, c.epsWages()); // EPS diversion on the same capped wage
        assertMoney(0, c.esiEmployee());
        assertMoney(200, c.professionalTax());
        // taxable 1,020,000−75,000=945,000 → 87A rebate wipes the slab tax.
        assertMoney(0, c.tds());
        // net = 85,000 − 3,000 PF − 200 PT − 0 TDS = 81,800
        assertMoney(81800, c.net());
        assertMoney(2405, c.gratuityProvision());
        assertMoney(0, c.statutoryBonus()); // wage ₹60,000 > ₹21,000 eligibility
        assertDays(0, c.lopDays());
    }

    @Test
    void esiThresholdInclusiveAtExactly21000() {
        PayslipComputation c = compute(sal(15000, 6000, 0, 0));
        assertInvariants(c);
        assertMoney(21000, c.gross());
        assertMoney(158, c.esiEmployee()); // ceil(21000 × 0.0075 = 157.5) → 158
        assertMoney(683, c.employerEsi());
        assertMoney(1800, c.pfEmployee());
        assertMoney(200, c.professionalTax());
        assertMoney(0, c.tds());
        assertMoney(18842, c.net());
        assertMoney(722, c.gratuityProvision());
        assertMoney(583, c.statutoryBonus()); // min(15000, 7000) × 8.33%
    }

    @Test
    void esiCliffAt21001PaysNoEsi() {
        PayslipComputation c = compute(sal(15000, 6000, 1, 0));
        assertMoney(21001, c.gross());
        assertMoney(0, c.esiEmployee());
        assertMoney(0, c.employerEsi());
    }

    @Test
    void ptSlabBoundariesViaEngine() {
        assertMoney(0, compute(sal(12000)).professionalTax());
        assertMoney(150, compute(sal(12001)).professionalTax());
        assertMoney(150, compute(sal(15000)).professionalTax());
        assertMoney(200, compute(sal(15001)).professionalTax());
    }

    @Test
    void ptAboveTopConfiguredSlabUsesTopAmount() {
        PayrollRuleConfig config = CFG.withProfessionalTax(new ProfessionalTaxConfig(
                true,
                List.of(new PtSlab(bd(12000), bd(0)), new PtSlab(bd(15000), bd(150))),
                null, null));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(50000), config, 22, 22));
        assertMoney(150, c.professionalTax());
    }

    @Test
    void eachDisabledComponentComputesToZero() {
        PayrollRuleConfig config = CFG
                .withPf(CFG.pf().withEnabled(false))
                .withEsi(CFG.esi().withEnabled(false))
                .withProfessionalTax(CFG.professionalTax().withEnabled(false))
                .withTds(CFG.tds().withEnabled(false))
                .withGratuity(new GratuityConfig(false, bd("0.0481")))
                .withStatutoryBonus(CFG.statutoryBonus().withEnabled(false));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(15000, 6000, 0, 0), config, 22, 22));
        assertInvariants(c);
        assertMoney(0, c.pfEmployee());
        assertMoney(0, c.esiEmployee());
        assertMoney(0, c.professionalTax());
        assertMoney(0, c.tds());
        assertMoney(0, c.gratuityProvision());
        assertMoney(0, c.statutoryBonus());
        // TS oracle: expect(c.net).toBe(c.gross)
        org.junit.jupiter.api.Assertions.assertEquals(0, c.gross().compareTo(c.net()));
    }

    // --- pro-rating & clamps ---

    @Test
    void lopProRateHalfMonth() {
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(22000, 11000, 0, 0), CFG, 20, 10));
        assertInvariants(c);
        assertMoney(11000, c.basic());
        assertMoney(5500, c.hra());
        assertMoney(16500, c.gross());
        assertMoney(1320, c.pfEmployee());
        assertMoney(124, c.esiEmployee());
        assertMoney(200, c.professionalTax());
        assertMoney(14856, c.net());
        assertMoney(529, c.gratuityProvision());
        // Unprorated wage ₹22,000 > ₹21,000 ceiling → not eligible.
        assertMoney(0, c.statutoryBonus());
    }

    @Test
    void statutoryBonusEligibilityUsesUnproratedWage() {
        // Full wage ₹22,000 (basic 15k + allowances 7k) — ineligible at half month.
        PayslipComputation ineligible = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(15000, 0, 7000, 0), CFG, 22, 11));
        assertMoney(0, ineligible.statutoryBonus());
        // Full wage ₹20,000 — eligible; half-month accrual = 7000 × 0.5 × 8.33%.
        PayslipComputation eligible = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(13000, 0, 7000, 0), CFG, 22, 11));
        assertMoney(292, eligible.statutoryBonus());
    }

    @Test
    void clampsPaidDaysIntoWorkingDays() {
        PayslipComputation over = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(22000), CFG, 20, 25));
        assertDays(20, over.paidDays());
        assertMoney(22000, over.gross());

        PayslipComputation under = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(22000), CFG, 20, -3));
        assertDays(0, under.paidDays());
        assertMoney(0, under.gross());
        assertMoney(0, under.professionalTax());
        assertMoney(0, under.net());
    }

    @Test
    void lopDaysCountsOnlyPayableWindowWhenPayableDaysGiven() {
        PayslipComputation joiner = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(26000), CFG, 26, 12).withPayableDays(new java.math.BigDecimal("12")));
        assertDays(0, joiner.lopDays()); // days before joining are NOT LOP
        PayslipComputation withLop = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(26000), CFG, 26, 10).withPayableDays(new java.math.BigDecimal("12")));
        assertDays(2, withLop.lopDays());
    }

    @Test
    void fractionalPaidDaysProrateByRatio() {
        // Wave AD: 25.5 paid of 26 working days (half-day LOP) on basic 26000
        // -> gross 26000 * 25.5/26 = 25500 exactly; lopDays = 0.5.
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(26000), CFG, 26, new java.math.BigDecimal("25.5")));
        assertInvariants(c);
        assertDays("25.5", c.paidDays());
        assertDays("0.5", c.lopDays());
        assertMoney(25500, c.gross());
    }

    // --- statutory employer contributions & wage bases ---

    @Test
    void pfWagesCappedAtCeilingEpsAndEdliTrackCeiling() {
        // Task 10 (C1): both shares on min(pfBaseWages, ceiling); pfBaseWages
        // here is basic ₹50,000 (wages-50 floor 50% × gross 70,000 = 35,000 does
        // not exceed it), ceiling ₹25,000 (FY2026-27 DEFAULT) → pfWages 25,000,
        // 12% × 25,000 = 3,000 per share; EPS wages = min(pfWages, ceiling).
        PayslipComputation c = compute(sal(50000, 20000, 0, 0));
        assertMoney(25000, c.pfWages());
        assertMoney(25000, c.epsWages());
        assertMoney(3000, c.pfEmployee());
        assertMoney(3000, c.employerPf());
        assertMoney(125, c.edli()); // 0.5% of the CAPPED wage ₹25,000 (FY 2026-27 DEFAULT preset)
        assertMoney(0, c.esiWages());
        assertMoney(0, c.employerEsi());
    }

    @Test
    void pfWagesBelowCeilingAreActualBasicEdliTracks() {
        PayslipComputation c = compute(sal(10000));
        assertMoney(10000, c.pfWages());
        assertMoney(10000, c.epsWages());
        assertMoney(1200, c.employerPf());
        assertMoney(50, c.edli());
    }

    @Test
    void esiWagesEqualGrossOnlyWhenEligibleInclusiveAtThreshold() {
        PayslipComputation at = compute(sal(15000, 6000, 0, 0));
        assertMoney(21000, at.gross());
        assertMoney(21000, at.esiWages());
        assertMoney(158, at.esiEmployee());
        assertMoney(683, at.employerEsi());

        PayslipComputation above = compute(sal(15000, 6000, 1, 0));
        assertMoney(21001, above.gross());
        assertMoney(0, above.esiWages());
        assertMoney(0, above.esiEmployee());
        assertMoney(0, above.employerEsi());
    }

    @Test
    void disabledPfZeroesWageBaseEmployerPfAndEdli() {
        PayrollRuleConfig config = CFG.withPf(CFG.pf().withEnabled(false));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(20000), config, 22, 22));
        assertMoney(0, c.pfWages());
        assertMoney(0, c.epsWages());
        assertMoney(0, c.pfEmployee());
        assertMoney(0, c.employerPf());
        assertMoney(0, c.edli());
    }

    @Test
    void proRatedBasicFeedsPfWageBaseBeforeCeiling() {
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(22000), CFG, 20, 10));
        assertMoney(11000, c.basic());
        assertMoney(11000, c.pfWages());
        assertMoney(1320, c.employerPf());
        assertMoney(55, c.edli());
    }

    // --- negative-input guards ---

    @Test
    void negativeComponentsAndOtherDeductionsClampToZero() {
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(-10000, -5000, -1, -1), CFG, 22, 22)
                        .withOtherDeductions(bd(-500)));
        assertInvariants(c);
        assertMoney(0, c.basic());
        assertMoney(0, c.gross());
        assertMoney(0, c.otherDeductions());
        assertMoney(0, c.professionalTax());
        assertMoney(0, c.net());
    }

    @Test
    void nonFiniteSalaryComponentBecomesZeroInsteadOfNaN() {
        // TS case uses Number.NaN for basicMonthly; BigDecimal cannot be NaN,
        // so null is the Java analogue (nonNeg maps it to 0, as TS nonNeg
        // maps NaN to 0 — payroll-engine-shared.ts).
        SalaryInput salary = new SalaryInput(null, bd(6000), bd(0), bd(0));
        PayslipComputation c = compute(salary);
        assertMoney(0, c.basic());
        assertMoney(6000, c.gross());
    }

    // --- TDS cases ---

    @Test
    void tdsWithSurchargeAt60LAnnualGross() {
        PayslipComputation c = compute(sal(500000));
        // taxable 59,25,000 → slab tax 13,57,500 + 10% surcharge → +4% cess
        // 15,52,980/yr → 1,29,415/month (TS derivation comment).
        assertMoney(129415, c.tds());
    }

    @Test
    void oldRegimeSeniorBasicExemption() {
        // Rebate disabled so slab math is observable.
        PayrollRuleConfig seniorCfg = CFG.withTds(CFG.tds()
                .withOldRebateLimitAnnual(bd(0))
                .withOldRebateMaxAmount(bd(0)));
        // TS oldProfile: declarations {} present (re-capped to 0).
        TaxProfileInput base = TaxProfileInput.empty("OLD").withDeclarations(Map.of());
        // Gross ₹30,000/mo → taxable ₹3,07,600 after ₹50,000 std and PT ₹200/mo.
        SalaryInput salary = sal(30000);

        PayslipComputation general = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, seniorCfg, 22, 22).withTaxProfile(base));
        assertInvariants(general);
        assertMoney(250, general.tds()); // (307600−250000)×5% ×1.04 /12 = 249.6 → 250

        PayslipComputation senior = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, seniorCfg, 22, 22)
                        .withTaxProfile(base.withSeniorFlags(true, null)));
        assertInvariants(senior);
        assertMoney(33, senior.tds()); // (307600−300000)×5% ×1.04 /12 = 32.9 → 33

        PayslipComputation verySenior = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, seniorCfg, 22, 22)
                        .withTaxProfile(base.withSeniorFlags(true, true)));
        assertInvariants(verySenior);
        assertMoney(0, verySenior.tds());
    }

    @Test
    void otherIncomeInTaxableIncome() {
        TaxProfileInput profile = TaxProfileInput.empty("NEW");
        SalaryInput salary = sal(106250);
        PayslipComputation without = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22).withTaxProfile(profile));
        assertInvariants(without);
        assertMoney(0, without.tds());
        // + ₹5,00,000 other income → taxable ₹17,00,000, slab tax ₹1,40,000
        // → ×1.04 cess /12 = 12,133/month (TS derivation comment).
        PayslipComputation withOther = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22)
                        .withTaxProfile(profile.withOtherIncome(bd(500000))));
        assertInvariants(withOther);
        assertMoney(12133, withOther.tds());
    }

    @Test
    void eightyGtiBaseMirrorsForm16EngineHalf() {
        // TS derivation: HRA exempt ₹1,80,000; GTI ₹8,87,600; legacy 80G
        // allowed ₹44,380; taxable ₹8,43,220 → OLD slab tax ×1.04 /12 = ₹7,032.
        SalaryInput salary = sal(50000, 20000, 15000, 0);
        TaxProfileInput profile = TaxProfileInput.empty("OLD")
                .withDeclarations(Map.of("80G", bd(100000)))
                .withRentPaidAnnual(bd(240000))
                .withMetroCity(true)
                .withOtherIncome(bd(100000));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22).withTaxProfile(profile));
        assertInvariants(c);
        assertMoney(7032, c.tds());
    }

    @Test
    void engineDoesNotClampNegativeNet() {
        // payroll-negative-net.test.ts engine half: gross ₹10,000; PF ₹1,200 +
        // ESI ₹75 (ceil), PT ₹0 (nil slab), TDS ₹0 (87A), other ₹50,000 →
        // net = 10,000 − 51,275 = −41,275. The run-layer gate that refuses to
        // persist this is service code (deferred), the engine math is not clamped.
        PayslipComputation comp = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(10000), CFG, 22, 22).withOtherDeductions(bd(50000)));
        assertMoney(10000, comp.gross());
        assertMoney(-41275, comp.net());
    }

    // --- helpers ---

    private static void assertDays(String expected, java.math.BigDecimal actual) {
        org.junit.jupiter.api.Assertions.assertEquals(0,
                new java.math.BigDecimal(expected).compareTo(actual),
                "expected " + expected + " days but got " + actual);
    }

    private static void assertDays(int expected, java.math.BigDecimal actual) {
        assertDays(Integer.toString(expected), actual);
    }
}
