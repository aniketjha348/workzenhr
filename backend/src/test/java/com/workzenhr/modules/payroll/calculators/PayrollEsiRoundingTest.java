package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;

import org.junit.jupiter.api.Test;

/**
 * Port of {@code payroll-esi-rounding.test.ts}: ESI shares round UP to the
 * next rupee ({@code Math.ceil} in {@code payroll-engine-core.ts}), never to
 * nearest — the one place the P0 engine does not use whole-rupee
 * {@code Math.round}.
 */
class PayrollEsiRoundingTest {

    private static PayslipComputation esi(long basicMonthly) {
        return PayrollEngineCore.computePayslip(ComputePayslipInput.of(
                sal(basicMonthly), PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22));
    }

    @Test
    void roundsBothSharesUpNotToNearest() {
        // gross 20,001: 0.75% = 150.0075 → 151 (nearest would give 150)
        //               3.25% = 650.0325 → 651 (nearest would give 650)
        PayslipComputation c = esi(20001);
        assertMoney(20001, c.esiWages());
        assertMoney(151, c.esiEmployee());
        assertMoney(651, c.employerEsi());
    }

    @Test
    void leavesExactRupeeAmountsUnchanged() {
        PayslipComputation c = esi(20000);
        assertMoney(150, c.esiEmployee());
        assertMoney(650, c.employerEsi());
    }

    @Test
    void keepsHalfRupeeThresholdCase() {
        PayslipComputation c = esi(21000);
        assertMoney(158, c.esiEmployee());
        assertMoney(683, c.employerEsi());
    }
}
