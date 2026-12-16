package com.workzenhr.modules.payroll.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Port of {@code tests/unit/financial-year.test.ts} (oracle cases verbatim),
 * plus boundary cases derived by reading {@code financial-year.ts}:
 * TS line 4/11 — month >= 4 starts a new FY, so 31 Mar 2026 is FY2025-26 and
 * 1 Apr 2026 is FY2026-27; the quarter table (TS lines 16–19) is asserted
 * month-by-month at each quarter's first month.
 */
class FinancialYearTest {

    @Test
    void fyMonthIndexMapsAprilTo1AndMarchTo12() {
        assertEquals(1, FinancialYear.fyMonthIndex(4));
        assertEquals(9, FinancialYear.fyMonthIndex(12));
        assertEquals(10, FinancialYear.fyMonthIndex(1));
        assertEquals(12, FinancialYear.fyMonthIndex(3));
    }

    @Test
    void fyStartYearRollsJanuaryMarchIntoPreviousCalendarYear() {
        assertEquals(2026, FinancialYear.fyStartYear(2026, 4));
        assertEquals(2026, FinancialYear.fyStartYear(2026, 12));
        assertEquals(2026, FinancialYear.fyStartYear(2027, 1));
        assertEquals(2025, FinancialYear.fyStartYear(2026, 3));
    }

    @Test
    void fyMonthsBeforeListsMonthsOldestFirst() {
        assertEquals(List.of(
                new FinancialYear.YearMonth(2026, 4),
                new FinancialYear.YearMonth(2026, 5),
                new FinancialYear.YearMonth(2026, 6)),
                FinancialYear.fyMonthsBefore(2026, 7));
    }

    @Test
    void fyMonthsBeforeCrossesCalendarYearBoundary() {
        List<FinancialYear.YearMonth> months = FinancialYear.fyMonthsBefore(2027, 2);
        assertEquals(10, months.size()); // Apr..Dec 2026 + Jan 2027
        assertEquals(new FinancialYear.YearMonth(2026, 4), months.get(0));
        assertEquals(new FinancialYear.YearMonth(2027, 1), months.get(months.size() - 1));
    }

    @Test
    void fyMonthsBeforeIsEmptyInApril() {
        assertTrue(FinancialYear.fyMonthsBefore(2026, 4).isEmpty());
    }

    @Test
    void remainingMonthsCountsCurrentMonth() {
        assertEquals(12, FinancialYear.remainingMonthsInFy(2026, 4, (String) null));
        assertEquals(9, FinancialYear.remainingMonthsInFy(2026, 7, (String) null));
        assertEquals(1, FinancialYear.remainingMonthsInFy(2027, 3, (String) null));
    }

    @Test
    void remainingMonthsCapsAtExitMonth() {
        assertEquals(1, FinancialYear.remainingMonthsInFy(2026, 7, "2026-07-15"));
        assertEquals(2, FinancialYear.remainingMonthsInFy(2026, 7, "2026-08-31"));
        assertEquals(1, FinancialYear.remainingMonthsInFy(2026, 7, "2026-06-30")); // already exited
    }

    @Test
    void remainingMonthsIgnoresExitsOutsideFinancialYear() {
        assertEquals(9, FinancialYear.remainingMonthsInFy(2026, 7, "2027-06-01"));
        assertEquals(9, FinancialYear.remainingMonthsInFy(2026, 7, (String) null));
    }

    // --- Derived boundary cases (reading financial-year.ts lines 3–20) ---

    @Test
    void mar31Apr1Boundary() {
        // TS: month >= 4 ? year : year - 1 (financialYearOf / currentFinancialYear).
        assertEquals("2025-26", FinancialYear.currentFinancialYear(LocalDate.of(2026, 3, 31)));
        assertEquals("2026-27", FinancialYear.currentFinancialYear(LocalDate.of(2026, 4, 1)));
        assertEquals("2025-26", FinancialYear.financialYearOf(2026, 3));
        assertEquals("2026-27", FinancialYear.financialYearOf(2026, 4));
        assertEquals("2026-27", FinancialYear.financialYearOf(2027, 1));
        assertEquals("2026-27", FinancialYear.financialYearOf(2026, 12));
    }

    @Test
    void currentQuarterAtEachQuarterStart() {
        // TS currentQuarter: Apr–Jun=1, Jul–Sep=2, Oct–Dec=3, else 4.
        assertEquals(1, FinancialYear.currentQuarter(LocalDate.of(2026, 4, 1)));
        assertEquals(2, FinancialYear.currentQuarter(LocalDate.of(2026, 7, 1)));
        assertEquals(3, FinancialYear.currentQuarter(LocalDate.of(2026, 10, 1)));
        assertEquals(4, FinancialYear.currentQuarter(LocalDate.of(2027, 1, 1)));
        assertEquals(4, FinancialYear.currentQuarter(LocalDate.of(2026, 3, 31)));
    }
}
