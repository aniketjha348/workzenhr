package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertInvariants;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of the salary-component-mode and Wages-50% cases from
 * {@code payroll-component-registry.test.ts} that exercise the P0 engine
 * ({@code payroll-engine-earnings.ts} + core). The TS parity cases synthesise
 * lines from the salary-component registry (P1 {@code salary-components.ts},
 * deferred); here the same four default lines are written out explicitly as
 * test fixtures with the registry flags transcribed from
 * {@code DEFAULT_SALARY_COMPONENTS} (salary-components.ts lines 55–102:
 * BASIC pf/esi/bonus=true; HRA pf=false, esi=true, bonus=false;
 * OTHER_ALLOWANCES pf=false, esi=true, bonus=true; VARIABLE_PAY pf=false,
 * esi=true, bonus=false — all EARNING, taxable). The TS
 * {@code evaluateComponentAmount} / validator cases are P1 and deferred.
 */
class PayrollComponentModeTest {

    private static final PayrollRuleConfig CFG = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    /** The 4 registry-default lines for a salary, as explicit fixtures (see class javadoc). */
    private static List<PayrollComponentLine> defaultLines(SalaryInput s) {
        return List.of(
                PayrollComponentLine.earning("BASIC", s.basicMonthly(), true, true, true),
                PayrollComponentLine.earning("HRA", s.hraMonthly(), false, true, false),
                PayrollComponentLine.earning("OTHER_ALLOWANCES", s.otherAllowancesMonthly(), false, true, true),
                PayrollComponentLine.earning("VARIABLE_PAY", s.variablePayMonthly(), false, true, false));
    }

    private static void assertParity(PayslipComputation legacy, PayslipComputation component) {
        assertEquals(0, legacy.basic().compareTo(component.basic()));
        assertEquals(0, legacy.hra().compareTo(component.hra()));
        assertEquals(0, legacy.allowances().compareTo(component.allowances()));
        assertEquals(0, legacy.variablePay().compareTo(component.variablePay()));
        assertEquals(0, legacy.gross().compareTo(component.gross()));
        assertEquals(0, legacy.pfEmployee().compareTo(component.pfEmployee()));
        assertEquals(0, legacy.employerPf().compareTo(component.employerPf()));
        assertEquals(0, legacy.pfWages().compareTo(component.pfWages()));
        assertEquals(0, legacy.epsWages().compareTo(component.epsWages()));
        assertEquals(0, legacy.edli().compareTo(component.edli()));
        assertEquals(0, legacy.esiEmployee().compareTo(component.esiEmployee()));
        assertEquals(0, legacy.employerEsi().compareTo(component.employerEsi()));
        assertEquals(0, legacy.esiWages().compareTo(component.esiWages()));
        assertEquals(0, legacy.professionalTax().compareTo(component.professionalTax()));
        assertEquals(0, legacy.tds().compareTo(component.tds()));
        assertEquals(0, legacy.otherDeductions().compareTo(component.otherDeductions()));
        assertEquals(0, legacy.totalDeductions().compareTo(component.totalDeductions()));
        assertEquals(0, legacy.net().compareTo(component.net()));
        assertEquals(0, legacy.gratuityProvision().compareTo(component.gratuityProvision()));
        assertEquals(0, legacy.statutoryBonus().compareTo(component.statutoryBonus()));
        BigDecimal legacyEc = legacy.employerContributions() == null ? BigDecimal.ZERO : legacy.employerContributions();
        BigDecimal compEc = component.employerContributions() == null ? BigDecimal.ZERO : component.employerContributions();
        assertEquals(0, legacyEc.compareTo(compEc));
        assertEquals(0, PayrollEngineSummary.summarizePayslips(List.of(legacy)).employerCost()
                .compareTo(PayrollEngineSummary.summarizePayslips(List.of(component)).employerCost()));
    }

    @Test
    void componentModeParityFullMonthHighEarner() {
        SalaryInput salary = sal(50000, 20000, 10000, 5000);
        PayslipComputation legacy = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22));
        PayslipComputation component = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22).withComponents(defaultLines(salary)));
        assertParity(legacy, component);
        assertMoney(85000, component.gross());
        // Task 10 (C1): pfWages capped at ₹25,000 → PF 3,000/share; net =
        // 85,000 − 3,000 − 200 PT = 81,800.
        assertMoney(81800, component.net());
        assertMoney(3000, component.pfEmployee());
        assertMoney(3000, component.employerPf());
        // 85000 + 3000 + 0 + 125 (EDLI on ₹25,000 capped wage) + 2405 (gratuity) + 0 (bonus)
        assertMoney(90530, PayrollEngineSummary.summarizePayslips(List.of(component)).employerCost());
    }

    @Test
    void componentModeParityMidMonthJoiner() {
        SalaryInput salary = sal(50000, 20000, 10000, 5000);
        PayslipComputation legacy = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 11));
        PayslipComputation component = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 11).withComponents(defaultLines(salary)));
        assertParity(legacy, component);
        assertMoney(25000, component.basic());
        assertMoney(42500, component.gross());
        assertMoney(39300, component.net());
        assertMoney(1203, component.gratuityProvision());
    }

    @Test
    void componentModeParityBelowPfCeiling() {
        SalaryInput salary = sal(12000, 3000, 1000, 0);
        PayslipComputation legacy = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22));
        PayslipComputation component = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22).withComponents(defaultLines(salary)));
        assertParity(legacy, component);
        assertMoney(12000, component.pfWages());
        assertMoney(12000, component.epsWages());
        assertMoney(1440, component.pfEmployee());
        assertMoney(14240, component.net());
        assertMoney(583, component.statutoryBonus());
    }

    @Test
    void componentModeParityEsiThreshold() {
        SalaryInput salary = sal(15000, 6000, 0, 0);
        PayslipComputation legacy = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22));
        PayslipComputation component = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 22).withComponents(defaultLines(salary)));
        assertParity(legacy, component);
        assertMoney(21000, component.esiWages());
        assertMoney(158, component.esiEmployee());
        assertMoney(683, component.employerEsi());
        assertMoney(18842, component.net());
        assertMoney(583, component.statutoryBonus());
    }

    @Test
    void componentModeBonusEligibilityOnUnproratedWage() {
        SalaryInput salary = sal(15000, 0, 7000, 0);
        PayslipComputation component = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(salary, CFG, 22, 11).withComponents(defaultLines(salary)));
        assertMoney(0, component.statutoryBonus());
    }

    @Test
    void emptyComponentsListIsComponentModeWithZeroEarnings() {
        // Derived from payroll-engine-core.ts TS comment: "An empty array is
        // component mode with zero earnings (not legacy)."
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(50000), CFG, 22, 22).withComponents(List.of()));
        assertInvariants(c);
        assertMoney(0, c.basic());
        assertMoney(0, c.gross());
        assertMoney(0, c.net());
    }

    // --- per-component wage-base flags ---

    @Test
    void daLineFlaggedInPfWageJoinsPfBase() {
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(20000), true, true, true),
                PayrollComponentLine.earning("DA", bd(10000), true, true, false),
                PayrollComponentLine.earning("HRA", bd(8000), false, true, false));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(20000, 8000, 0, 0), CFG, 22, 22).withComponents(lines));
        // Task 10 (C1): flag sum BASIC+DA = 30,000, capped at ₹25,000 ceiling →
        // PF 12% × 25,000 = 3,000.
        assertMoney(25000, c.pfWages());
        assertMoney(25000, c.epsWages()); // capped at the FY 2026-27 ceiling ₹25,000
        assertMoney(3000, c.pfEmployee());
        assertMoney(38000, c.gross());
        // Gratuity stays on the BASIC key line, not the PF base.
        assertMoney(962, c.gratuityProvision());
    }

    @Test
    void esiThresholdTestsInEsiWageSumNotGross() {
        // Wages-50% explicitly OFF here: this case pins the raw inEsiWage flag
        // sum semantics. With the floor ON (FY 2026-27 default) the same lines
        // floor the ESI wage to 50% of gross — covered in
        // PayrollPfCeilingAndWages50Test.
        PayrollRuleConfig wages50Off = CFG.withWages50(new Wages50Config(false));
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(10000), true, true, true),
                PayrollComponentLine.earning("SPECIAL_ALLOWANCE", bd(21000), false, false, false));
        PayslipComputation c = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(sal(10000), wages50Off, 22, 22).withComponents(lines));
        assertMoney(31000, c.gross());
        assertMoney(10000, c.esiWages());
        assertMoney(75, c.esiEmployee());
    }

    // --- Wages-50% ---

    private static final SalaryInput WAGES50_SALARY = sal(20000, 30000, 20000, 10000); // gross 80000

    @Test
    void wages50LegacyModeLiftsPfBaseToHalfGross() {
        PayrollRuleConfig enabledCfg = CFG.withWages50(new Wages50Config(true));
        PayslipComputation on = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(WAGES50_SALARY, enabledCfg, 22, 22));
        // Task 10 (C1): floor lifts pfBaseWages to 40,000, ceiling caps pfWages
        // at 25,000 → PF 3,000/share.
        assertMoney(25000, on.pfWages());
        assertMoney(25000, on.epsWages()); // EPS capped at the FY 2026-27 ceiling ₹25,000
        assertMoney(3000, on.pfEmployee());
        assertMoney(3000, on.employerPf());
        assertMoney(125, on.edli()); // 0.5% of capped ₹25,000

        // OFF case now disables explicitly (the shipped default has the floor ON).
        // OFF pfBaseWages 20,000 < ceiling → PF 2,400 unchanged; net diff =
        // 3,000 − 2,400 = 600 (PT/TDS identical both sides).
        PayrollRuleConfig disabledCfg = CFG.withWages50(new Wages50Config(false));
        PayslipComputation off = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(WAGES50_SALARY, disabledCfg, 22, 22));
        assertMoney(20000, off.pfWages());
        assertMoney(2400, off.pfEmployee());
        assertEquals(0, off.net().subtract(bd(600)).compareTo(on.net()));
    }

    @Test
    void wages50ComponentModeSameUpliftAndParity() {
        PayrollRuleConfig enabledCfg = CFG.withWages50(new Wages50Config(true));
        PayslipComputation on = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(WAGES50_SALARY, enabledCfg, 22, 22)
                        .withComponents(defaultLines(WAGES50_SALARY)));
        // Task 10 (C1): floored wage 40,000 capped at ₹25,000 → PF 3,000.
        assertMoney(25000, on.pfWages());
        assertMoney(25000, on.epsWages());
        assertMoney(3000, on.pfEmployee());

        PayslipComputation legacyOn = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(WAGES50_SALARY, enabledCfg, 22, 22));
        assertParity(legacyOn, on);
    }

    // --- DEDUCTION / EMPLOYER_CONTRIBUTION / BENEFIT lines ---

    private static final SalaryInput HIGH_EARNER = sal(50000, 20000, 10000, 5000);

    private static PayslipComputation baseComponent() {
        return PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(HIGH_EARNER, CFG, 22, 22).withComponents(defaultLines(HIGH_EARNER)));
    }

    @Test
    void deductionLineAddsToOtherDeductionsAndProrates() {
        var lines = new java.util.ArrayList<>(defaultLines(HIGH_EARNER));
        lines.add(new PayrollComponentLine("RECOVERY_FEE", "DEDUCTION", bd(3000), false, false, false, false));
        PayslipComputation with = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(HIGH_EARNER, CFG, 22, 22).withComponents(lines));
        assertEquals(0, baseComponent().gross().compareTo(with.gross()));
        assertMoney(3000, with.otherDeductions());
        assertEquals(0, baseComponent().totalDeductions().add(bd(3000)).compareTo(with.totalDeductions()));
        assertEquals(0, baseComponent().net().subtract(bd(3000)).compareTo(with.net()));

        PayslipComputation half = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(HIGH_EARNER, CFG, 22, 11).withComponents(lines));
        assertMoney(1500, half.otherDeductions());
    }

    @Test
    void employerContributionLineRaisesEmployerCostOnly() {
        var lines = new java.util.ArrayList<>(defaultLines(HIGH_EARNER));
        lines.add(new PayrollComponentLine("NPS_EMPLOYER", "EMPLOYER_CONTRIBUTION", bd(4000), false, false, false, false));
        PayslipComputation with = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(HIGH_EARNER, CFG, 22, 22).withComponents(lines));
        assertEquals(0, baseComponent().net().compareTo(with.net()));
        assertMoney(4000, with.employerContributions());
        assertEquals(0, PayrollEngineSummary.summarizePayslips(List.of(baseComponent())).employerCost()
                .add(bd(4000))
                .compareTo(PayrollEngineSummary.summarizePayslips(List.of(with)).employerCost()));
    }

    @Test
    void benefitReimbursementInfoLinesHaveNoEffect() {
        var lines = new java.util.ArrayList<>(defaultLines(HIGH_EARNER));
        lines.add(new PayrollComponentLine("MEDICLAIM", "BENEFIT", bd(9999), false, false, false, false));
        lines.add(new PayrollComponentLine("FUEL_REIMB", "REIMBURSEMENT", bd(2222), false, false, false, false));
        lines.add(new PayrollComponentLine("CTC_NOTE", "INFO", bd(1111), false, false, false, false));
        PayslipComputation with = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(HIGH_EARNER, CFG, 22, 22).withComponents(lines));
        assertEquals(0, baseComponent().net().compareTo(with.net()));
        assertEquals(0, baseComponent().gross().compareTo(with.gross()));
        assertEquals(0, PayrollEngineSummary.summarizePayslips(List.of(baseComponent())).employerCost()
                .compareTo(PayrollEngineSummary.summarizePayslips(List.of(with)).employerCost()));
    }
}
