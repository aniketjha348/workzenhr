package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Port of {@code payroll-pf-exempt.test.ts}: PF-trust (exempt) employees get
 * no statutory PF/EDLI deduction in the engine; ESI/PT/TDS are unaffected.
 */
class PayrollPfExemptTest {

    private static final SalaryInput SALARY = sal(20000, 8000, 22000, 0);

    private static PayslipComputation compute(Boolean pfExempt) {
        return PayrollEngineCore.computePayslip(ComputePayslipInput.of(
                SALARY, PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22)
                .withPfExempt(pfExempt));
    }

    @Test
    void exemptHasNoPfEdliOrEmployerPf() {
        PayslipComputation normal = compute(null);
        PayslipComputation exempt = compute(true);
        assertTrue(normal.pfEmployee().signum() > 0);
        assertMoney(0, exempt.pfEmployee());
        assertMoney(0, exempt.employerPf());
        assertMoney(0, exempt.edli());
        assertMoney(0, exempt.pfWages());
        // Only the employee PF changes net pay.
        assertEquals(0, normal.net().add(normal.pfEmployee()).compareTo(exempt.net()));
    }

    @Test
    void exemptStillDeductsEsiPtAndTdsNormally() {
        PayslipComputation normal = compute(null);
        PayslipComputation exempt = compute(true);
        assertEquals(0, normal.esiEmployee().compareTo(exempt.esiEmployee()));
        assertEquals(0, normal.professionalTax().compareTo(exempt.professionalTax()));
        assertEquals(0, normal.tds().compareTo(exempt.tds()));
        // Sanity on nonzero deductions actually present (gross ₹50,000 → PT ₹200):
        assertMoney(200, exempt.professionalTax());
        assertMoney(0, exempt.tds()); // taxable ₹5,25,000 after std deduction → 87A wipes it
    }

    @Test
    void pfExemptFalseBehavesLikeAbsent() {
        // Derived from payroll-engine-core.ts (`!input.pfExempt`): false and
        // absent are the same branch.
        PayslipComputation absent = compute(null);
        PayslipComputation explicitFalse = compute(false);
        assertEquals(0, absent.net().compareTo(explicitFalse.net()));
        assertEquals(0, absent.pfEmployee().compareTo(explicitFalse.pfEmployee()));
    }
}
