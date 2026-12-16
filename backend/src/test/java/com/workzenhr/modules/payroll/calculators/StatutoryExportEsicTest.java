package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.workzenhr.modules.payroll.calculators.StatutoryExportEsic.EsicRow;
import com.workzenhr.modules.payroll.calculators.StatutoryExportEsic.EsicTotals;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Golden tests for {@link StatutoryExportEsic}: CRLF CSV, column order
 * esiNumber,employeeCode,employeeName,esiWages,esiEmployee,employerEsi,
 * totalContribution (derived employee+employer), sorted by ESI number.
 */
class StatutoryExportEsicTest {

    private static final String HEADER =
            "esiNumber,employeeCode,employeeName,esiWages,esiEmployee,employerEsi,totalContribution\r\n";

    private static EsicRow asha() {
        return new EsicRow("31001234560001", "E-101", "Asha Rao", bd(15000), bd(113), bd(488));
    }

    private static EsicRow vikram() {
        return new EsicRow("31001234560002", "E-102", "Vikram Shah", bd(18000), bd(135), bd(585));
    }

    @Test
    void goldenSortedByEsiNumberWithDerivedTotal() {
        // Input deliberately reversed.
        String csv = StatutoryExportEsic.build(List.of(vikram(), asha()));
        assertEquals(HEADER
                        + "31001234560001,E-101,Asha Rao,15000.00,113.00,488.00,601.00\r\n"
                        + "31001234560002,E-102,Vikram Shah,18000.00,135.00,585.00,720.00\r\n",
                csv);
    }

    @Test
    void quotesNamesWithCommasLikePayrollCsv() {
        EsicRow row = new EsicRow("31001234560003", "E-103", "Rao, Asha", bd(10000), bd(75), bd(325));
        assertEquals(HEADER
                        + "31001234560003,E-103,\"Rao, Asha\",10000.00,75.00,325.00,400.00\r\n",
                StatutoryExportEsic.build(List.of(row)));
    }

    @Test
    void formulaLikeNameAndCodeAreNeutralized() {
        EsicRow row = new EsicRow("=1+1", "+E-105", "@SUM(A1)", bd(10000), bd(75), bd(325));
        assertEquals(HEADER
                        + "'=1+1,'+E-105,'@SUM(A1),10000.00,75.00,325.00,400.00\r\n",
                StatutoryExportEsic.build(List.of(row)));
    }

    @Test
    void nullAmountsRenderZeroAndPaiseRoundingApplies() {
        EsicRow row = new EsicRow("31001234560004", "E-104", "Meena Iyer",
                bd("10000.005"), null, bd("325.004"));
        assertEquals(HEADER
                        + "31001234560004,E-104,Meena Iyer,10000.01,0.00,325.00,325.00\r\n",
                StatutoryExportEsic.build(List.of(row)));
    }

    @Test
    void emptyAndNullInputYieldHeaderOnly() {
        assertEquals(HEADER, StatutoryExportEsic.build(List.of()));
        assertEquals(HEADER, StatutoryExportEsic.build(null));
    }

    @Test
    void totalsSumColumns() {
        EsicTotals totals = StatutoryExportEsic.totals(List.of(asha(), vikram()));
        assertEquals(2, totals.employeeCount());
        assertMoney("33000", totals.esiWages());
        assertMoney("248", totals.esiEmployee());
        assertMoney("1073", totals.employerEsi());
        assertMoney("1321", totals.totalContribution());
    }
}
