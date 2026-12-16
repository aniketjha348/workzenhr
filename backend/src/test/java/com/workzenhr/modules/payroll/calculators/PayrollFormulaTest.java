package com.workzenhr.modules.payroll.calculators;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wave AC safe-DSL tests: arithmetic, MIN/MAX/IF, comparisons, division by
 * zero, and loud failures on unknown identifiers/syntax. Oracles are exact
 * BigDecimal values derived by hand from the inputs.
 */
class PayrollFormulaTest {

    private static PayrollFormula.Context ctx(String basic, String gross, String ctc, String running) {
        return new PayrollFormula.Context(bd(basic), bd(gross), bd(ctc), bd(running));
    }

    private static BigDecimal bd(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static void assertFormula(String expected, String expression, PayrollFormula.Context context) {
        BigDecimal actual = PayrollFormula.evaluate(expression, context);
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                expression + " -> expected " + expected + " but got " + actual);
    }

    @Test
    void arithmeticPrecedenceAndParentheses() {
        PayrollFormula.Context c = ctx("50000", "75000", "900000", "60000");
        assertFormula("55000", "BASIC+5000", c);
        assertFormula("20000", "BASIC*0.4", c);
        assertFormula("62500", "(BASIC+GROSS)/2", c); // (50000+75000)/2
        assertFormula("55000", "BASIC+10000/2", c); // division binds tighter: 50000+5000
        assertFormula("-50000", "-BASIC", c);
        assertFormula("60000", "basic + 10000", c); // case-insensitive variables
    }

    @Test
    void minMaxAndIfWithComparisons() {
        PayrollFormula.Context c = ctx("50000", "75000", "900000", "60000");
        assertFormula("20000", "MIN(BASIC*0.4, 25000)", c);
        assertFormula("25000", "MIN(BASIC*0.6, 25000)", c);
        assertFormula("30000", "MAX(BASIC*0.6, 10000)", c);
        assertFormula("20000", "IF(BASIC>40000, BASIC*0.4, BASIC*0.2)", c);
        assertFormula("10000", "IF(BASIC<=40000, BASIC*0.4, BASIC*0.2)", c);
        assertFormula("60000", "IF(RUNNING==60000, RUNNING, 0)", c);
        assertFormula("1", "IF(GROSS>=CTC/12, 1, 0)", c); // 75000 >= 75000
    }

    @Test
    void runningAndCtcVariables() {
        PayrollFormula.Context c = ctx("50000", "75000", "900000", "55000");
        assertFormula("55000", "RUNNING", c);
        assertFormula("47000", "CTC/12-RUNNING+27000", c); // 75000 - 55000 + 27000
    }

    @Test
    void divisionByZeroYieldsZero() {
        PayrollFormula.Context c = ctx("50000", "0", "900000", "0");
        assertFormula("0", "BASIC/GROSS", c);
        assertFormula("0", "BASIC/0", c);
        assertFormula("50000", "BASIC", c);
    }

    @Test
    void nullContextValuesReadAsZero() {
        PayrollFormula.Context c = new PayrollFormula.Context(null, null, null, bd("12000"));
        assertFormula("12000", "RUNNING+BASIC+GROSS+CTC", c);
        assertFormula("0", "BASIC*0.4", c);
    }

    @Test
    void unknownVariableFunctionAndSyntaxFailLoudly() {
        PayrollFormula.Context c = ctx("50000", "75000", "900000", "0");
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("FOO+1", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("ROUND(BASIC)", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("BASIC**2", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("BASIC+", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("   ", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate(null, c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("BASIC 5000", c));
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate("MIN(BASIC)", c));
    }

    @Test
    void excessiveNestingFailsLoudly() {
        PayrollFormula.Context c = ctx("50000", "75000", "900000", "0");
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            deep.append('(');
        }
        deep.append("BASIC");
        for (int i = 0; i < 200; i++) {
            deep.append(')');
        }
        assertThrows(IllegalArgumentException.class, () -> PayrollFormula.evaluate(deep.toString(), c));
    }

    @Test
    void componentReferencesResolveEarlierLinesOnly() {
        // Wave AD: an earlier-evaluated line's key is visible; a self,
        // forward or unknown reference fails loudly (no cycles possible).
        PayrollFormula.Context withLines = new PayrollFormula.Context(
                bd("50000"), bd("75000"), bd("900000"), bd("51000"),
                java.util.Map.of("ALLOW", bd("1000"), "HRA_BASIC", bd("20000")));
        assertFormula("5100", "ALLOW*0.1 + BASIC*0.1", withLines); // 100 + 5000
        assertFormula("20000", "HRA_BASIC", withLines);
        assertFormula("20000", "hra_basic", withLines); // case-insensitive keys
        // Built-ins win over a colliding component key.
        PayrollFormula.Context colliding = new PayrollFormula.Context(
                bd("50000"), bd("75000"), bd("900000"), bd("0"),
                java.util.Map.of("BASIC", bd("7")));
        assertFormula("50000", "BASIC", colliding);
        // Without the map entry the same expression is unknown -> loud throw.
        assertThrows(IllegalArgumentException.class,
                () -> PayrollFormula.evaluate("SELF+1", withLines));
        assertThrows(IllegalArgumentException.class,
                () -> PayrollFormula.evaluate("FUTURE_LINE+1", withLines));
    }

    @Test
    void decimalDivisionUses128DigitContext() {
        PayrollFormula.Context c = ctx("100000", "3", "900000", "0");
        BigDecimal value = PayrollFormula.evaluate("BASIC/GROSS", c);
        assertTrue(value.compareTo(new BigDecimal("33333.33")) > 0
                        && value.compareTo(new BigDecimal("33333.34")) < 0,
                "100000/3 should be near 33333.333..., got " + value);
    }
}
