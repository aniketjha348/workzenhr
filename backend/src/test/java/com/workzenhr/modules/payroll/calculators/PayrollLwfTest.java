package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertInvariants;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of the engine/normalize describe blocks in {@code payroll-lwf.test.ts}.
 * The TS file's ABSOLUTE RULE is preserved: the ₹100/₹200 amounts below are
 * TEST FIXTURE ONLY dummy values proving config → engine plumbing; they are
 * NOT statutory LWF rates for any state. Shipped presets are intentionally
 * EMPTY (asserted in {@code StatutoryPresetsTest}). The TS validator describe
 * block is out of scope here (validators are not calculators); the preset-empty
 * block is covered in {@code StatutoryPresetsTest}.
 */
class PayrollLwfTest {

    private static final PayrollRuleConfig CFG = PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG;

    // TEST FIXTURE ONLY — dummy amounts, NOT statutory LWF rates for any state.
    private static final PayrollRuleConfig ENABLED_CFG = CFG.withLwf(
            new LwfConfig(true, bd(100), bd(200)));

    private static final SalaryInput SALARY = sal(50000, 20000, 10000, 5000);

    @Test
    void disabledAndAbsentLwfDeductNothingAndLeaveNetUnchanged() {
        PayrollRuleConfig absentCfg = CFG.withLwf(null);
        PayslipComputation disabled = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, CFG, 22, 22));
        PayslipComputation absent = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, absentCfg, 22, 22));

        assertInvariants(disabled);
        assertInvariants(absent);
        assertMoney(0, disabled.lwf());
        assertMoney(0, disabled.lwfEmployer());
        assertMoney(0, absent.lwf());
        assertMoney(0, absent.lwfEmployer());
        // Task 10 (C1): same ₹85,000 gross — PF capped ₹25,000 → 3,000, PT 200,
        // TDS 0 → net 81,800 (was 78,800 at uncapped PF 6,000).
        assertMoney(81800, disabled.net());
        assertEquals(0, disabled.net().compareTo(absent.net()));
        assertEquals(0, disabled.totalDeductions().compareTo(absent.totalDeductions()));
        assertEquals(0, PayrollEngineSummary.summarizePayslips(List.of(absent)).employerCost()
                .compareTo(PayrollEngineSummary.summarizePayslips(List.of(disabled)).employerCost()));
    }

    @Test
    void enabledFixtureReducesNetAndRaisesEmployerCost() {
        PayslipComputation disabled = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, CFG, 22, 22));
        PayslipComputation enabled = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, ENABLED_CFG, 22, 22));

        assertInvariants(enabled);
        assertMoney(100, enabled.lwf());
        assertMoney(200, enabled.lwfEmployer());
        assertEquals(0, disabled.totalDeductions().add(bd(100)).compareTo(enabled.totalDeductions()));
        assertEquals(0, disabled.net().subtract(bd(100)).compareTo(enabled.net()));
        assertEquals(0, PayrollEngineSummary.summarizePayslips(List.of(disabled)).employerCost()
                .add(bd(200))
                .compareTo(PayrollEngineSummary.summarizePayslips(List.of(enabled)).employerCost()));
    }

    @Test
    void flatMonthlyAmountWithoutProrationInV1() {
        PayslipComputation half = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, ENABLED_CFG, 22, 11));
        assertInvariants(half);
        assertMoney(100, half.lwf());
        assertMoney(200, half.lwfEmployer());
    }

    @Test
    void appliesInComponentModeToo() {
        List<PayrollComponentLine> components = List.of(
                PayrollComponentLine.earning("BASIC", bd(50000), true, true, true));
        PayslipComputation disabled = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, CFG, 22, 22).withComponents(components));
        PayslipComputation enabled = PayrollEngineCore.computePayslip(
                ComputePayslipInput.of(SALARY, ENABLED_CFG, 22, 22).withComponents(components));

        assertInvariants(enabled);
        assertMoney(100, enabled.lwf());
        assertMoney(200, enabled.lwfEmployer());
        assertEquals(0, disabled.net().subtract(bd(100)).compareTo(enabled.net()));
        assertEquals(0, PayrollEngineSummary.summarizePayslips(List.of(disabled)).employerCost()
                .add(bd(200))
                .compareTo(PayrollEngineSummary.summarizePayslips(List.of(enabled)).employerCost()));
    }

    @Test
    void shippedDefaultIsDisabledWithZeroAmountsAndNormalizeFills() {
        assertEquals(new LwfConfig(false, bd(0), bd(0)), CFG.lwf());
        PayrollRuleConfig legacy = CFG.withLwf(null);
        assertEquals(new LwfConfig(false, bd(0), bd(0)),
                PayrollEngineConfig.normalizeRuleConfig(legacy).lwf());
        assertEquals(new LwfConfig(true, bd(100), bd(200)),
                PayrollEngineConfig.normalizeRuleConfig(ENABLED_CFG).lwf());
    }
}
