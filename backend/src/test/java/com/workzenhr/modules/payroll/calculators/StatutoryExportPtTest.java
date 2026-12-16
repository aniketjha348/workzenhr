package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.workzenhr.modules.payroll.calculators.StatutoryExportPt.PtRow;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Golden tests for {@link StatutoryExportPt}: per-employee statement sorted by
 * state, period, employee code; per-state/per-period summary grouping.
 */
class StatutoryExportPtTest {

    private static final String HEADER =
            "employeeCode,employeeName,state,gross,professionalTax,period\r\n";

    private static PtRow ashaMh() {
        return new PtRow("E-101", "Asha Rao", "MH", bd(30000), bd(300), 4, 2026);
    }

    private static PtRow vikramMh() {
        return new PtRow("E-102", "Vikram Shah", "MH", bd(25000), bd(300), 4, 2026);
    }

    private static PtRow meenaKa() {
        return new PtRow("E-103", "Meena Iyer", "KA", bd(40000), bd(200), 4, 2026);
    }

    @Test
    void goldenStatementSortedByStateThenCode() {
        // Input deliberately unsorted.
        assertEquals(HEADER
                        + "E-103,Meena Iyer,KA,40000.00,200.00,2026-04\r\n"
                        + "E-101,Asha Rao,MH,30000.00,300.00,2026-04\r\n"
                        + "E-102,Vikram Shah,MH,25000.00,300.00,2026-04\r\n",
                StatutoryExportPt.build(List.of(vikramMh(), ashaMh(), meenaKa())));
    }

    @Test
    void periodRendersZeroPaddedMonth() {
        assertEquals("2026-04", StatutoryExportPt.period(2026, 4));
        assertEquals("2026-12", StatutoryExportPt.period(2026, 12));
        assertEquals("2026-04", StatutoryExportPt.period(ashaMh()));
    }

    @Test
    void goldenSummaryGroupsByStateAndPeriod() {
        assertEquals("state,period,employeeCount,gross,professionalTax\r\n"
                        + "KA,2026-04,1,40000.00,200.00\r\n"
                        + "MH,2026-04,2,55000.00,600.00\r\n",
                StatutoryExportPt.buildSummary(List.of(vikramMh(), meenaKa(), ashaMh())));
    }

    @Test
    void summarySeparatesPeriodsWithinSameState() {
        PtRow may = new PtRow("E-101", "Asha Rao", "MH", bd(30000), bd(300), 5, 2026);
        assertEquals("state,period,employeeCount,gross,professionalTax\r\n"
                        + "MH,2026-04,1,30000.00,300.00\r\n"
                        + "MH,2026-05,1,30000.00,300.00\r\n",
                StatutoryExportPt.buildSummary(List.of(may, ashaMh())));
    }

    @Test
    void quotesNamesWithCommasAndNullMoneyRendersZero() {
        PtRow row = new PtRow("E-104", "Rao, Asha", "DL", null, null, 4, 2026);
        assertEquals(HEADER + "E-104,\"Rao, Asha\",DL,0.00,0.00,2026-04\r\n",
                StatutoryExportPt.build(List.of(row)));
    }

    @Test
    void emptyAndNullInputYieldHeaderOnly() {
        assertEquals(HEADER, StatutoryExportPt.build(List.of()));
        assertEquals(HEADER, StatutoryExportPt.build(null));
        assertEquals("state,period,employeeCount,gross,professionalTax\r\n",
                StatutoryExportPt.buildSummary(null));
    }

    @Test
    void moneyUsesPaiseRounding() {
        PtRow row = new PtRow("E-105", "Rounding Case", "GJ", bd("10000.005"), bd("200.004"), 4, 2026);
        assertEquals(HEADER + "E-105,Rounding Case,GJ,10000.01,200.00,2026-04\r\n",
                StatutoryExportPt.build(List.of(row)));
    }

    @Test
    void moneySumCheckHelperSanity() {
        // Guard the test helper itself against scale surprises.
        assertMoney("600", bd(300).add(bd(300)));
    }
}
