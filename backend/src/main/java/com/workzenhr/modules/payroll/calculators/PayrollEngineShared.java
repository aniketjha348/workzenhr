package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Port of {@code payroll-engine-shared.ts}: leaf helpers shared by the engine.
 *
 * <p><b>Rounding (critical):</b> TS {@code round = (n) => Math.round(n)} rounds to
 * whole rupees, ties toward positive infinity. {@link #round(BigDecimal)}
 * replicates exactly that as {@code floor(n + 0.5)} — for the non-negative money
 * the engine produces this equals {@code RoundingMode.HALF_UP}, but for a
 * (hypothetical) negative input Math.round(-1.5) is -1 while HALF_UP would give
 * -2. We mirror TS, not HALF_UP. ESI in TS uses {@code Math.ceil} separately;
 * see {@link #ceil(BigDecimal)}. Paise rounding ({@code round2}) exists only in
 * the Chapter VI-A calculator and is deliberately not used here.</p>
 */
public final class PayrollEngineShared {

    /** TS {@code EDLI_RATE = 0.005} — fixed by the EPF Act, not tenant-configurable. */
    public static final BigDecimal EDLI_RATE = new BigDecimal("0.005");

    private static final BigDecimal HALF = new BigDecimal("0.5");

    private PayrollEngineShared() {
    }

    /** TS {@code round}: whole-rupee {@code Math.round} semantics ({@code floor(n+0.5)}). */
    public static BigDecimal round(BigDecimal n) {
        if (n == null) {
            return BigDecimal.ZERO.setScale(0);
        }
        return n.add(HALF).setScale(0, RoundingMode.FLOOR);
    }

    /** TS {@code Math.ceil} to the next rupee (exact rupees stay unchanged). */
    public static BigDecimal ceil(BigDecimal n) {
        if (n == null) {
            return BigDecimal.ZERO.setScale(0);
        }
        return n.setScale(0, RoundingMode.CEILING);
    }

    /**
     * TS {@code nonNeg}: finite inputs clamp at 0, non-finite become 0.
     * {@link BigDecimal} cannot be NaN/Infinity, so {@code null} is the
     * non-finite analogue. The returned value keeps the input's scale/value
     * when positive (TS keeps the number as-is).
     */
    public static BigDecimal nonNeg(BigDecimal n) {
        if (n == null) {
            return BigDecimal.ZERO;
        }
        return n.signum() < 0 ? BigDecimal.ZERO : n;
    }

    /** TS {@code ?? 0} / {@code ??} defaulting for a nullable money/rate value. */
    public static BigDecimal orZero(BigDecimal n) {
        return n == null ? BigDecimal.ZERO : n;
    }

    /** {@code max(0, n)} without the non-finite (null) mapping of {@link #nonNeg}. */
    public static BigDecimal maxZero(BigDecimal n) {
        if (n == null) {
            return BigDecimal.ZERO;
        }
        return n.signum() < 0 ? BigDecimal.ZERO : n;
    }
}
