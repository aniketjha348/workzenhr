package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Port of the TS {@code ytd} object in {@code payroll-engine-core.ts} /
 * {@code payroll-engine-tds.ts} ({@code ComputeTdsInput.ytd}): prior months'
 * gross/TDS plus the remaining-months count for the true-up. {@code pt},
 * {@code basic} and {@code hra} are nullable (TS optional) — absent means
 * "not supplied", treated as 0 by the TDS annualisation, exactly as TS
 * {@code ?? 0} does.
 */
public record YtdContext(
        BigDecimal gross,
        BigDecimal tds,
        int remainingMonths,
        BigDecimal pt,
        BigDecimal basic,
        BigDecimal hra) {

    public static YtdContext of(BigDecimal gross, BigDecimal tds, int remainingMonths) {
        return new YtdContext(gross, tds, remainingMonths, null, null, null);
    }

    public YtdContext withPt(BigDecimal v) {
        return new YtdContext(gross, tds, remainingMonths, v, basic, hra);
    }

    public YtdContext withBasic(BigDecimal v) {
        return new YtdContext(gross, tds, remainingMonths, pt, v, hra);
    }

    public YtdContext withHra(BigDecimal v) {
        return new YtdContext(gross, tds, remainingMonths, pt, basic, v);
    }
}
