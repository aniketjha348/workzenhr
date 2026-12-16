package com.workzenhr.modules.payroll.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.math.BigDecimal;

/** Shared test helpers for the payroll calculator port tests. */
final class CalculatorAssertions {

    private CalculatorAssertions() {
    }

    static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }

    static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    /** Scale-insensitive money equality (whole-rupee calculator outputs vs expected literals). */
    static void assertMoney(String expected, BigDecimal actual) {
        assertNotNull(actual, "expected money " + expected + " but was null");
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    static void assertMoney(long expected, BigDecimal actual) {
        assertMoney(String.valueOf(expected), actual);
    }

    static SalaryInput sal(long basic, long hra, long otherAllowances, long variablePay) {
        return new SalaryInput(bd(basic), bd(hra), bd(otherAllowances), bd(variablePay));
    }

    static SalaryInput sal(long basic) {
        return SalaryInput.basicOnly(bd(basic));
    }

    static SalaryInput sal(String basic, String hra, String otherAllowances, String variablePay) {
        return new SalaryInput(bd(basic), bd(hra), bd(otherAllowances), bd(variablePay));
    }

    /**
     * TS {@code assertInvariants} from payroll-engine.test.ts / payroll-lwf.test.ts:
     * gross = basic+hra+allowances+variablePay;
     * totalDeductions = pf+esi+tds+pt+lwf+other; net = gross − totalDeductions.
     */
    static void assertInvariants(PayslipComputation c) {
        assertEquals(0, c.basic().add(c.hra()).add(c.allowances()).add(c.variablePay()).compareTo(c.gross()),
                () -> "gross decomposition broken: " + c);
        BigDecimal lwf = c.lwf() == null ? BigDecimal.ZERO : c.lwf();
        assertEquals(0, c.pfEmployee().add(c.esiEmployee()).add(c.tds()).add(c.professionalTax())
                        .add(lwf).add(c.otherDeductions()).compareTo(c.totalDeductions()),
                () -> "totalDeductions decomposition broken: " + c);
        assertEquals(0, c.gross().subtract(c.totalDeductions()).compareTo(c.net()),
                () -> "net broken: " + c);
    }
}
