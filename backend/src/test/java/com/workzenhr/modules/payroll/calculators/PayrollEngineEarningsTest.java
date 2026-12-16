package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Focused tests for {@code payroll-engine-earnings.ts} (TS has no direct unit
 * test for {@code computeEarningsBases}; expectations derived by reading its
 * legacy and component branches, lines 45–85). Whole-rupee rounding per
 * bucket/line is the TS {@code round} behaviour.
 */
class PayrollEngineEarningsTest {

    @Test
    void legacyModeProratesBucketsAndDerivesWageBases() {
        // ratio 0.5 (half month): basic 22000→11000, hra 11000→5500, gross 16500,
        // pfBase=basic, esiBase=gross, bonusWageFull=basic+other (unprorated),
        // basicFull=basic.
        var bases = PayrollEngineEarnings.computeEarningsBases(
                sal(22000, 11000, 0, 0), null, new BigDecimal("0.5"));
        assertMoney(11000, bases.basic());
        assertMoney(5500, bases.hra());
        assertMoney(0, bases.allowances());
        assertMoney(0, bases.variablePay());
        assertMoney(16500, bases.gross());
        assertMoney(11000, bases.pfBase());
        assertMoney(16500, bases.esiBase());
        assertMoney(22000, bases.bonusWageFull());
        assertMoney(22000, bases.basicFull());
        assertMoney(0, bases.componentDeductions());
        assertMoney(0, bases.employerContributions());
    }

    @Test
    void componentModeSumsFlaggedLinesAndKeepsBonusWageUnprorated() {
        // TS component branch: prorated sums for pf/esi bases, FULL amounts for
        // bonusWageFull and basicFull (BASIC key).
        List<PayrollComponentLine> lines = List.of(
                PayrollComponentLine.earning("BASIC", bd(15000), true, true, true),
                PayrollComponentLine.earning("OTHER_ALLOWANCES", bd(7000), false, true, true));
        var bases = PayrollEngineEarnings.computeEarningsBases(
                sal(0), lines, new BigDecimal("0.5"));
        assertMoney(7500, bases.basic());
        assertMoney(3500, bases.allowances());
        assertMoney(11000, bases.gross());
        assertMoney(7500, bases.pfBase());
        assertMoney(11000, bases.esiBase());
        assertMoney(22000, bases.bonusWageFull()); // 15000+7000 full-month sum
        assertMoney(15000, bases.basicFull());
    }

    @Test
    void legacyNegativeAmountsClampViaNonNeg() {
        // TS nonNeg(salary.basicMonthly) — negative buckets become 0 before proration.
        var bases = PayrollEngineEarnings.computeEarningsBases(
                sal(-10000, 6000, 0, 0), null, BigDecimal.ONE);
        assertMoney(0, bases.basic());
        assertMoney(6000, bases.hra());
        // bonusWageFull = basic + otherAllowances only (TS legacy branch) — HRA excluded.
        assertMoney(0, bases.bonusWageFull()); // nonNeg(-10000) + nonNeg(0) = 0
        assertMoney(0, bases.basicFull());
    }
}
