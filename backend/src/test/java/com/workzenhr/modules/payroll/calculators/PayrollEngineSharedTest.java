package com.workzenhr.modules.payroll.calculators;

import org.junit.jupiter.api.Test;

/**
 * Focused tests for {@code payroll-engine-shared.ts} leaf helpers (no direct TS
 * unit test covers them; expectations derived by reading the TS definitions):
 * {@code round = Math.round} (whole rupees, ties toward +inf),
 * {@code nonNeg} (clamp at 0; non-finite → 0, here null),
 * {@code EDLI_RATE = 0.005}, and the {@code Math.ceil} used for ESI shares in
 * {@code payroll-engine-core.ts}.
 */
class PayrollEngineSharedTest {

    @Test
    void roundIsWholeRupeeHalfUpForPositives() {
        // Derivations: Math.round(157.5)=158 (cited in payroll-engine.test.ts ESI case),
        // Math.round(2.4)=2, Math.round(2.5)=3.
        CalculatorAssertions.assertMoney(158, PayrollEngineShared.round(CalculatorAssertions.bd("157.5")));
        CalculatorAssertions.assertMoney(2, PayrollEngineShared.round(CalculatorAssertions.bd("2.4")));
        CalculatorAssertions.assertMoney(3, PayrollEngineShared.round(CalculatorAssertions.bd("2.5")));
        CalculatorAssertions.assertMoney(0, PayrollEngineShared.round(CalculatorAssertions.bd("0.49")));
    }

    @Test
    void roundMirrorsMathRoundForNegativesNotHalfUp() {
        // Math.round(-1.5) = -1 (ties toward +infinity), unlike RoundingMode.HALF_UP (-2).
        // Money in the engine is non-negative; this pins the TS-equivalence deliberately.
        CalculatorAssertions.assertMoney(-1, PayrollEngineShared.round(CalculatorAssertions.bd("-1.5")));
        CalculatorAssertions.assertMoney(-2, PayrollEngineShared.round(CalculatorAssertions.bd("-1.6")));
    }

    @Test
    void nonNegClampsNegativesAndNullToZero() {
        CalculatorAssertions.assertMoney(0, PayrollEngineShared.nonNeg(CalculatorAssertions.bd("-5")));
        CalculatorAssertions.assertMoney(0, PayrollEngineShared.nonNeg(null));
        CalculatorAssertions.assertMoney(5, PayrollEngineShared.nonNeg(CalculatorAssertions.bd("5")));
    }

    @Test
    void ceilRoundsUpToNextRupee() {
        // payroll-esi-rounding.test.ts: 20001 x 0.75% = 150.0075 -> ceil 151.
        CalculatorAssertions.assertMoney(151, PayrollEngineShared.ceil(CalculatorAssertions.bd("150.0075")));
        CalculatorAssertions.assertMoney(150, PayrollEngineShared.ceil(CalculatorAssertions.bd("150")));
    }

    @Test
    void edliRateIsTranscribed() {
        CalculatorAssertions.assertMoney("0.005", PayrollEngineShared.EDLI_RATE);
    }
}
