package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.modules.payroll.calculators.Contractor26qExport.ChallanRow;
import com.workzenhr.modules.payroll.calculators.Contractor26qExport.DeducteeRow;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Golden tests for {@link Contractor26qExport}. The pinned shape is
 * WorkZenHR's documented 26Q layout (see the builder javadoc — NOT a verified
 * FVU/NSDL file, so these goldens pin OUR format): notice line, {@code #META}
 * totals line, {@code D} deductee lines (name, PAN, section, period,
 * amount paid, TDS, rate-percent), {@code C} challan lines (BSR, serial,
 * date, amount, interest).
 */
class Contractor26qExportTest {

    private static final String NOTICE =
            "# WorkZenHR 26Q-shaped export - NOT a verified FVU/NSDL 26Q file; transform and validate before filing\r\n";

    private static DeducteeRow asha() {
        return new DeducteeRow("Asha Rao", "ABCDE1234F", "TECHNICAL_194J",
                bd(50000), bd(1000), bd("0.02"), 2026, 7);
    }

    private static DeducteeRow vikram() {
        return new DeducteeRow("Vikram Shah", "FGHIJ5678K", "PROFESSIONAL_194J",
                bd(40000), bd(4000), bd("0.10"), 2026, 8);
    }

    private static ChallanRow julyChallan() {
        return new ChallanRow("HDFC0001234", "0009876", LocalDate.of(2026, 7, 7), bd(1000), bd(0));
    }

    private static ChallanRow septemberChallan() {
        return new ChallanRow("SBIN0281234", "0001234", LocalDate.of(2026, 9, 28), bd(5000), bd(50));
    }

    @Test
    void goldenTwoContractorsTwoChallansSortedByPeriodAndDate() {
        // Input deliberately reversed on both sections: deductees sort by
        // period (Jul before Aug), challans by deposit date.
        String text = Contractor26qExport.build("2026-27", 2,
                List.of(vikram(), asha()),
                List.of(septemberChallan(), julyChallan()));

        assertEquals(NOTICE
                + "#META|2026-27|2|2|2|5000|6000|50\r\n"
                + "D|Asha Rao|ABCDE1234F|TECHNICAL_194J|2026-07|50000|1000|2\r\n"
                + "D|Vikram Shah|FGHIJ5678K|PROFESSIONAL_194J|2026-08|40000|4000|10\r\n"
                + "C|HDFC0001234|0009876|2026-07-07|1000|0\r\n"
                + "C|SBIN0281234|0001234|2026-09-28|5000|50\r\n", text);
    }

    @Test
    void goldenCustomDelimiterLeavesNoticeUndelimited() {
        String text = Contractor26qExport.build("2026-27", 2,
                List.of(asha()), List.of(julyChallan()), ";");

        assertEquals(NOTICE
                + "#META;2026-27;2;1;1;1000;1000;0\r\n"
                + "D;Asha Rao;ABCDE1234F;TECHNICAL_194J;2026-07;50000;1000;2\r\n"
                + "C;HDFC0001234;0009876;2026-07-07;1000;0\r\n", text);
    }

    @Test
    void blankDelimiterFallsBackToDefault() {
        assertEquals(Contractor26qExport.build("2026-27", 2, List.of(asha()), List.of()),
                Contractor26qExport.build("2026-27", 2, List.of(asha()), List.of(), "  "));
        assertEquals(Contractor26qExport.build("2026-27", 2, List.of(asha()), List.of()),
                Contractor26qExport.build("2026-27", 2, List.of(asha()), List.of(), null));
    }

    @Test
    void emptyQuarterYieldsNoticeAndZeroMetaOnly() {
        String expected = NOTICE + "#META|2026-27|2|0|0|0|0|0\r\n";
        assertEquals(expected, Contractor26qExport.build("2026-27", 2, List.of(), List.of()));
        assertEquals(expected, Contractor26qExport.build("2026-27", 2, null, null));
    }

    @Test
    void samePeriodDeducteesSortByPanThenName() {
        DeducteeRow betaPan = new DeducteeRow("Zed Bee", "ZZZZZ9999Z", "TECHNICAL_194J",
                bd(10000), bd(200), bd("0.02"), 2026, 7);
        DeducteeRow alphaPanZulu = new DeducteeRow("Zulu Aye", "AAAAA1111A", "TECHNICAL_194J",
                bd(10000), bd(200), bd("0.02"), 2026, 7);
        DeducteeRow alphaPanAble = new DeducteeRow("Able Aye", "AAAAA1111A", "TECHNICAL_194J",
                bd(10000), bd(200), bd("0.02"), 2026, 7);

        String text = Contractor26qExport.build("2026-27", 2,
                List.of(betaPan, alphaPanZulu, alphaPanAble), List.of());

        assertTrue(text.indexOf("Able Aye") < text.indexOf("Zulu Aye"), text);
        assertTrue(text.indexOf("Zulu Aye") < text.indexOf("Zed Bee"), text);
    }

    @Test
    void moneyRoundsWholeRupeeAndNullRendersZero() {
        // 50000.50 -> 50001 (engine round), 1000.49 -> 1000; meta sums the
        // rendered values, so deducted total is 1000 not the raw fraction.
        DeducteeRow row = new DeducteeRow("Round Case", "ROUND1234P", "TECHNICAL_194J",
                bd("50000.50"), bd("1000.49"), bd("0.025"), 2026, 9);
        DeducteeRow nulls = DeducteeRow.of(null, null, null, null, null, null, null);

        String text = Contractor26qExport.build("2026-27", 2, List.of(row, nulls), List.of());

        assertTrue(text.contains("#META|2026-27|2|2|0|1000|0|0\r\n"), text);
        assertTrue(text.contains("D|Round Case|ROUND1234P|TECHNICAL_194J|2026-09|50001|1000|2.5\r\n"), text);
        // Null period sorts first and renders empty fields, never dropped.
        assertTrue(text.contains("D|||||0|0|0\r\n"), text);
    }

    @Test
    void panIsUpperCasedAndDelimiterInTextIsSanitised() {
        DeducteeRow row = new DeducteeRow("A|B\nC  D", "abcde1234f", "TECHNICAL_194J",
                bd(100), bd(10), bd("0.10"), 2026, 7);

        String text = Contractor26qExport.build("2026-27", 2, List.of(row), List.of());

        assertTrue(text.contains("D|A B C D|ABCDE1234F|TECHNICAL_194J|2026-07|100|10|10\r\n"), text);
    }

    @Test
    void totalsSumRenderedWholeRupees() {
        var totals = Contractor26qExport.totals(
                List.of(asha(), vikram()), List.of(julyChallan(), septemberChallan()));

        assertEquals(2, totals.deducteeCount());
        assertEquals(2, totals.challanCount());
        assertMoney("5000", totals.totalTdsDeducted());
        assertMoney("6000", totals.totalChallanAmount());
        assertMoney("50", totals.totalInterest());

        var empty = Contractor26qExport.totals(null, null);
        assertEquals(0, empty.deducteeCount());
        assertMoney("0", empty.totalTdsDeducted());
    }
}
