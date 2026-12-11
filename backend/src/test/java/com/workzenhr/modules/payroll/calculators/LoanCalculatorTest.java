package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of {@code tests/unit/loan.test.ts} and
 * {@code tests/unit/payroll-loan-recovery.test.ts} (oracle values verbatim):
 * EMI, amortisation schedule (paise rounding, last-row drift absorption),
 * strict-due-order recovery allocation with the ₹0.50 payslip-rounding
 * tolerance, and the loan-closure run lock.
 */
class LoanCalculatorTest {

    private static List<BigDecimal> amounts(String... values) {
        List<BigDecimal> out = new ArrayList<>();
        for (String v : values) {
            out.add(bd(v));
        }
        return out;
    }

    private static LoanScheduleInput schedule(String principal, String rate, int tenure, int year, int month) {
        return LoanScheduleInput.of(bd(principal), bd(rate), tenure, year, month);
    }

    // --- computeEmi (loan.test.ts) ---

    @Test
    void zeroRateDegradesToPrincipalOverTenure() {
        assertMoney("10000", LoanCalculator.computeEmi(bd(120000), bd(0), 12));
    }

    @Test
    void standardReducingBalanceEmi() {
        // 1,00,000 @ 12% p.a. for 12 months → 8,884.88 (TS oracle)
        assertMoney("8884.88", LoanCalculator.computeEmi(bd(100000), bd(12), 12));
    }

    @Test
    void invalidInputsReturnZeroInsteadOfNaN() {
        assertMoney("0", LoanCalculator.computeEmi(bd(0), bd(12), 12));
        assertMoney("0", LoanCalculator.computeEmi(bd(-5), bd(12), 12));
        assertMoney("0", LoanCalculator.computeEmi(bd(100000), bd(12), 0));
    }

    @Test
    void derivedNonPositiveRateDegradesToPrincipalOverTenure() {
        // Derived by reading computeEmi (loan.ts:29-30): a negative monthly
        // rate fails the !(r > 0) check exactly like zero, giving P/n.
        assertMoney("10000", LoanCalculator.computeEmi(bd(120000), bd(-12), 12));
        // Java null rate: TS undefined/NaN rate also fails !(r > 0) and
        // returns roundMoney(P/n) — same branch (loan.ts:29-30).
        // 100000/12 = 8333.3333... -> 8333.33.
        assertMoney("8333.33", LoanCalculator.computeEmi(bd(100000), null, 12));
        // Java null principal maps to the !(principal > 0) guard.
        assertMoney("0", LoanCalculator.computeEmi(null, bd(12), 12));
    }

    // --- buildLoanSchedule / scheduleTotals (loan.test.ts) ---

    @Test
    void producesExactlyTenureRowsAndRepaysPrincipalToThePaisa() {
        List<LoanScheduleRow> rows = LoanCalculator.buildLoanSchedule(
                schedule("100000", "12", 12, 2026, 1));
        assertEquals(12, rows.size());
        ScheduleTotals totals = LoanCalculator.scheduleTotals(rows);
        assertMoney("100000", totals.principal());
        // Interest is real money: the employee pays more than the principal.
        assertTrue(totals.interest().signum() > 0);
        assertEquals(0, LoanCalculator.roundMoney(bd(100000).add(totals.interest())).compareTo(totals.amount()));
    }

    @Test
    void monthYearRollsOverCalendarBoundary() {
        List<LoanScheduleRow> rows = LoanCalculator.buildLoanSchedule(
                schedule("60000", "0", 3, 2026, 12));
        assertEquals(List.of("2026-12", "2027-1", "2027-2"),
                rows.stream().map(r -> r.periodYear() + "-" + r.periodMonth()).toList());
    }

    @Test
    void zeroInterestScheduleSplitsEvenlyLastRowAbsorbsRounding() {
        List<LoanScheduleRow> rows = LoanCalculator.buildLoanSchedule(
                schedule("1000", "0", 3, 2026, 4));
        assertMoney("1000", LoanCalculator.scheduleTotals(rows).principal());
        assertMoney("333.34", rows.get(2).principalPortion());
    }

    @Test
    void fixedEmiBelowFirstMonthInterestYieldsNoSchedule() {
        LoanScheduleInput input = new LoanScheduleInput(bd(100000), bd(24), 12, 2026, 1, bd(100));
        assertTrue(LoanCalculator.buildLoanSchedule(input).isEmpty());
    }

    @Test
    void invalidTenureOrStartMonthReturnsEmptySchedule() {
        assertTrue(LoanCalculator.buildLoanSchedule(schedule("1000", "10", 0, 2026, 1)).isEmpty());
        assertTrue(LoanCalculator.buildLoanSchedule(schedule("1000", "10", 6, 2026, 13)).isEmpty());
        // Derived boundary of the same guard (loan.ts:56): startMonth < 1.
        assertTrue(LoanCalculator.buildLoanSchedule(schedule("1000", "10", 6, 2026, 0)).isEmpty());
    }

    @Test
    void fixedEmiOverrideStillMaturesAtTenureEnd() {
        LoanScheduleInput input = new LoanScheduleInput(bd(100000), bd(12), 6, 2026, 1, bd(20000));
        List<LoanScheduleRow> rows = LoanCalculator.buildLoanSchedule(input);
        assertEquals(6, rows.size());
        assertMoney("100000", LoanCalculator.scheduleTotals(rows).principal());
    }

    @Test
    void derivedZeroOverrideFallsBackToComputedEmi() {
        // Derived by reading buildLoanSchedule (loan.ts:59): emiOverride is
        // used only when truthy and > 0, so a 0 override falls back to the
        // computed EMI. At 0% the computed EMI is 120000/12 = 10000 flat.
        LoanScheduleInput input = new LoanScheduleInput(bd(120000), bd(0), 12, 2026, 1, bd(0));
        List<LoanScheduleRow> rows = LoanCalculator.buildLoanSchedule(input);
        assertEquals(12, rows.size());
        ScheduleTotals totals = LoanCalculator.scheduleTotals(rows);
        assertMoney("120000", totals.principal());
        assertMoney("0", totals.interest());
        for (LoanScheduleRow row : rows) {
            assertMoney("10000", row.amount());
        }
        // Java guard: a null input object yields no schedule (TS would
        // throw destructuring it).
        assertTrue(LoanCalculator.buildLoanSchedule(null).isEmpty());
    }

    @Test
    void derivedScheduleTotalsOfEmptyScheduleAreZero() {
        // Derived by reading scheduleTotals reduce on [] (loan.ts:84-93):
        // the {0,0,0} seed is returned unchanged.
        ScheduleTotals totals = LoanCalculator.scheduleTotals(List.of());
        assertMoney("0", totals.principal());
        assertMoney("0", totals.interest());
        assertMoney("0", totals.amount());
    }

    // --- roundMoney (loan.test.ts) ---

    @Test
    void roundMoneyRoundsToPaise() {
        assertMoney("1234.57", LoanCalculator.roundMoney(bd("1234.567")));
        assertMoney("0.3", LoanCalculator.roundMoney(bd("0.1").add(bd("0.2"))));
    }

    // --- allocateLoanRecovery strict due order (loan.test.ts) ---

    @Test
    void stopsAtFirstUnaffordableInstallment() {
        // Budget covers the second (₹1,000) but not the first (₹5,000):
        // strict due order recovers NEITHER in this run.
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(amounts("5000", "1000"), bd(1000));
        assertEquals(List.of(), a.recoveredIndices());
        assertMoney("1000", a.remaining());
        // First fits, second doesn't, third would fit the leftover — still stops.
        LoanRecoveryAllocation b = LoanCalculator.allocateLoanRecovery(amounts("1000", "5000", "100"), bd(1100));
        assertEquals(List.of(0), b.recoveredIndices());
        assertMoney("100", b.remaining());
    }

    @Test
    void recoversDueOrderPrefixWhenBudgetCoversExactly() {
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(
                amounts("1000", "2000", "3000"), bd(3000));
        assertEquals(List.of(0, 1), a.recoveredIndices());
        assertMoney("0", a.remaining());
    }

    @Test
    void keepsHalfRupeePayslipRoundingToleranceBeforeStopping() {
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(amounts("333.33", "5000"), bd(333));
        assertEquals(List.of(0), a.recoveredIndices());
        assertMoney("0", a.remaining());
    }

    // --- payroll-loan-recovery.test.ts ---

    @Test
    void recoversInstallmentThePayslipRoundedDownToRupee() {
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(amounts("333.33"), bd(333));
        assertEquals(List.of(0), a.recoveredIndices());
        assertMoney("0", a.remaining());
    }

    @Test
    void zeroInterestThreeMonthScheduleFullyRecoveredFromThree333Deductions() {
        List<LoanScheduleRow> rows = LoanCalculator.buildLoanSchedule(schedule("1000", "0", 3, 2026, 4));
        assertEquals(List.of("333.33", "333.33", "333.34"),
                rows.stream().map(r -> r.amount().toPlainString()).toList());
        // Month 1 deduction is ₹333 (Math.round of the installment).
        List<BigDecimal> firstOnly = rows.subList(0, 1).stream().map(LoanScheduleRow::amount).toList();
        assertEquals(List.of(0),
                LoanCalculator.allocateLoanRecovery(firstOnly, bd(333)).recoveredIndices());
        List<BigDecimal> all = rows.stream().map(LoanScheduleRow::amount).toList();
        assertEquals(List.of(0, 1, 2),
                LoanCalculator.allocateLoanRecovery(all, bd(1000)).recoveredIndices());
    }

    @Test
    void neverRecoversInstallmentDeductionDoesNotCover() {
        // A whole rupee short is beyond rounding: do not shrink the loan.
        assertEquals(List.of(),
                LoanCalculator.allocateLoanRecovery(amounts("5000"), bd(4999)).recoveredIndices());
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(amounts("5000"), bd(4000));
        assertEquals(List.of(), a.recoveredIndices());
        assertMoney("4000", a.remaining());
    }

    @Test
    void consumesBudgetInScheduleOrder() {
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(amounts("5000", "5000"), bd(5000));
        assertEquals(List.of(0), a.recoveredIndices());
        assertMoney("0", a.remaining());
        LoanRecoveryAllocation b = LoanCalculator.allocateLoanRecovery(amounts("5000.4", "5000.4"), bd(10001));
        assertEquals(List.of(0, 1), b.recoveredIndices());
        assertMoney("0.2", b.remaining());
    }

    @Test
    void stopsInsteadOfSkippingToSmallerLaterInstallment() {
        LoanRecoveryAllocation a = LoanCalculator.allocateLoanRecovery(amounts("6000", "500"), bd(5500));
        assertEquals(List.of(), a.recoveredIndices());
        assertMoney("5500", a.remaining());
        LoanRecoveryAllocation b = LoanCalculator.allocateLoanRecovery(amounts("1000", "6000", "500"), bd(1500));
        assertEquals(List.of(0), b.recoveredIndices());
        assertMoney("500", b.remaining());
    }

    @Test
    void handlesEmptyAndNonFiniteInput() {
        LoanRecoveryAllocation empty = LoanCalculator.allocateLoanRecovery(List.of(), bd(100));
        assertEquals(List.of(), empty.recoveredIndices());
        assertMoney("100", empty.remaining());

        // TS NaN budget -> Java null; TS NaN amount -> Java null element
        // (clamps to 0, so it is "recovered" at zero cost — TS oracle).
        LoanRecoveryAllocation nanBudget = LoanCalculator.allocateLoanRecovery(amounts("100"), null);
        assertEquals(List.of(), nanBudget.recoveredIndices());
        assertMoney("0", nanBudget.remaining());

        List<BigDecimal> withNullAmount = new ArrayList<>();
        withNullAmount.add(null);
        LoanRecoveryAllocation nanAmount = LoanCalculator.allocateLoanRecovery(withNullAmount, bd(100));
        assertEquals(List.of(0), nanAmount.recoveredIndices());
        assertMoney("100", nanAmount.remaining());
    }

    @Test
    void derivedNegativeBudgetAndNullAmountsGuards() {
        // Derived by reading allocateLoanRecovery (loan.ts:125): the budget
        // clamps via Math.max(0, ...) to 0, so a negative budget recovers
        // nothing and reports 0 remaining (0 + 0.5 < amount stops at once).
        LoanRecoveryAllocation negative = LoanCalculator.allocateLoanRecovery(amounts("100"), bd(-50));
        assertEquals(List.of(), negative.recoveredIndices());
        assertMoney("0", negative.remaining());
        // Java guard: a null amounts list recovers nothing and returns the
        // paise-rounded budget (TS would throw reading .length).
        LoanRecoveryAllocation noAmounts = LoanCalculator.allocateLoanRecovery(null, bd("100.005"));
        assertEquals(List.of(), noAmounts.recoveredIndices());
        assertMoney("100.01", noAmounts.remaining());
    }

    // --- loan closure run lock (payroll-loan-recovery.test.ts) ---

    @Test
    void persistedPayslipLocksClosureInEveryUnpaidStatus() {
        for (String status : List.of("DRAFT", "PENDING_APPROVAL", "APPROVED")) {
            assertTrue(LoanCalculator.LOAN_LOCKING_RUN_STATUSES.contains(status), status);
        }
    }

    @Test
    void paidOrCancelledRunsNoLongerLockClosure() {
        assertFalse(LoanCalculator.LOAN_LOCKING_RUN_STATUSES.contains("PAID"));
        assertFalse(LoanCalculator.LOAN_LOCKING_RUN_STATUSES.contains("CANCELLED"));
    }
}
