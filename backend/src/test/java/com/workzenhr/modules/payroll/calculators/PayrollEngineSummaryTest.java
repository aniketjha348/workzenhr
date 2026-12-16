package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.sal;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of the {@code workingDaysForMonth} and {@code summarizePayslips} describe
 * blocks in {@code payroll-engine.test.ts} (oracle values verbatim), plus a
 * derived absent-optional-fields case (TS {@code ?? 0} in
 * {@code payroll-engine-summary.ts}).
 */
class PayrollEngineSummaryTest {

    @Test
    void december2026Has27WorkingDaysExcluding4Sundays() {
        assertEquals(27, PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of()));
    }

    @Test
    void weekdayHolidaySubtractsSundayHolidayDoesNotDoubleSubtract() {
        assertEquals(26, PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of("2026-12-25")));
        assertEquals(26, PayrollEngineSummary.workingDaysForMonth(
                2026, 12, List.of("2026-12-25", "2026-12-06"))); // 6 Dec 2026 is a Sunday
    }

    @Test
    void explicitSundayMatchesDefault() {
        assertEquals(PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of()),
                PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of(), List.of(0)));
    }

    @Test
    void customFriSatWeekend() {
        assertEquals(23, PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of(), List.of(5, 6)));
    }

    @Test
    void emptyWeeklyOffCountsAllDaysAndSatSunWeekend() {
        assertEquals(31, PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of(), List.of()));
        assertEquals(23, PayrollEngineSummary.workingDaysForMonth(2026, 12, List.of(), List.of(0, 6)));
    }

    @Test
    void summarizeEmptySumsToZero() {
        var s = PayrollEngineSummary.summarizePayslips(List.of());
        assertEquals(0, s.employeeCount());
        assertMoney(0, s.totalGross());
        assertMoney(0, s.totalDeductions());
        assertMoney(0, s.totalTds());
        assertMoney(0, s.totalNet());
        assertMoney(0, s.employerCost());
    }

    @Test
    void employerCostIdentity() {
        PayslipComputation a = PayrollEngineCore.computePayslip(ComputePayslipInput.of(
                sal(50000, 20000, 0, 0), PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22));
        PayslipComputation b = PayrollEngineCore.computePayslip(ComputePayslipInput.of(
                sal(15000, 6000, 0, 0), PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, 22, 22));
        var s = PayrollEngineSummary.summarizePayslips(List.of(a, b));
        assertEquals(2, s.employeeCount());
        assertEquals(0, a.gross().add(b.gross()).compareTo(s.totalGross()));
        assertEquals(0, a.net().add(b.net()).compareTo(s.totalNet()));
        BigDecimal expectedCost = a.gross().add(a.employerPf()).add(a.employerEsi()).add(a.edli())
                .add(a.gratuityProvision()).add(a.statutoryBonus())
                .add(b.gross()).add(b.employerPf()).add(b.employerEsi()).add(b.edli())
                .add(b.gratuityProvision()).add(b.statutoryBonus());
        assertEquals(0, expectedCost.compareTo(s.employerCost()));
    }

    @Test
    void absentLwfEmployerAndEmployerContributionsCountAsZero() {
        // Derived from payroll-engine-summary.ts: (p.lwfEmployer ?? 0) +
        // (p.employerContributions ?? 0). Null fields here are the Java
        // analogue of the TS optional fields being absent on manual fixtures.
        PayslipComputation fixture = new PayslipComputation(
                22, bd(22), bd(0),
                bd(1000), bd(0), bd(0), bd(0), bd(1000),
                bd(0), bd(0), bd(0), bd(0),
                null, null,
                bd(0), bd(0), bd(1000),
                bd(0), bd(0), bd(0), bd(0), bd(0), bd(0),
                bd(0), bd(0), null);
        var s = PayrollEngineSummary.summarizePayslips(List.of(fixture));
        assertMoney(1000, s.employerCost());
        assertMoney(1000, s.totalGross());
    }
}
