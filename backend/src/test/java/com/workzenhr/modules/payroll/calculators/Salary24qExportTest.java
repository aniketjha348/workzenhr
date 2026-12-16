package com.workzenhr.modules.payroll.calculators;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Golden strings pinning WorkZenHR's documented 24Q-shaped export format (not a verified FVU file). */
class Salary24qExportTest {

    private static Salary24qExport.DeducteeRow deductee(String name, String pan, String gross, String tds,
                                                        int year, int month) {
        return new Salary24qExport.DeducteeRow(name, pan,
                new BigDecimal(gross), new BigDecimal(tds), year, month);
    }

    private static Salary24qExport.ChallanRow challan(String bsr, String serial, String date, String amount,
                                                      String interest) {
        return new Salary24qExport.ChallanRow(bsr, serial,
                date == null ? null : LocalDate.parse(date),
                new BigDecimal(amount), new BigDecimal(interest));
    }

    @Test
    void fullQuarterGolden() {
        String text = Salary24qExport.build("2026-27", 2, "mumh12345a",
                List.of(deductee("Asha Verma", "abcdef1234g", "110000", "3900", 2026, 8),
                        deductee("Ravi Rao", "xyzab9876h", "50000", "0", 2026, 7)),
                List.of(challan("0510001", "0042", "2026-09-07", "3900", "50")),
                "|");

        assertThat(text).isEqualTo(
                Salary24qExport.NOTICE_LINE + "\r\n"
                        + "#META|2026-27|2|MUMH12345A|2|1|3900|3900|50\r\n"
                        + "D|Ravi Rao|XYZAB9876H|2026-07|50000|0|0\r\n"
                        + "D|Asha Verma|ABCDEF1234G|2026-08|110000|3900|3.55\r\n"
                        + "C|0510001|0042|2026-09-07|3900|50\r\n");
    }

    @Test
    void customDelimiterKeepsNoticeUndelimited() {
        String text = Salary24qExport.build("2026-27", 1, null,
                List.of(deductee("A;B", "p", "1000", "10", 2026, 5)),
                List.of(),
                ";");

        assertThat(text).startsWith(Salary24qExport.NOTICE_LINE + "\r\n");
        assertThat(text).contains("#META;2026-27;1;;1;0;10;0;0\r\n");
        // Free text sanitised: the delimiter inside the name becomes a space.
        assertThat(text).contains("D;A B;P;2026-05;1000;10;1\r\n");
    }

    @Test
    void blankDelimiterFallsBackToDefault() {
        assertThat(Salary24qExport.build("2026-27", 3, "T", List.of(), List.of(), " "))
                .isEqualTo(Salary24qExport.build("2026-27", 3, "T", List.of(), List.of()));
    }

    @Test
    void emptyQuarterEmitsNoticeAndZeroMeta() {
        String text = Salary24qExport.build("2026-27", 4, "tan-1", List.of(), List.of());

        assertThat(text).isEqualTo(Salary24qExport.NOTICE_LINE + "\r\n"
                + "#META|2026-27|4|TAN-1|0|0|0|0|0\r\n");
    }

    @Test
    void nullEntriesSkippedAndSortStable() {
        Salary24qExport.DeducteeRow b = deductee("B", "pan2", "10", "0", 2026, 7);
        Salary24qExport.DeducteeRow a = deductee("A", "pan1", "10", "0", 2026, 7);
        String text = Salary24qExport.build("2026-27", 2, null,
                java.util.Arrays.asList(b, null, a), java.util.Arrays.asList(null, challan("b", "s", "2026-07-01", "1", "0")));

        int first = text.indexOf("D|A|PAN1");
        int second = text.indexOf("D|B|PAN2");
        assertThat(first).isPositive();
        assertThat(second).isGreaterThan(first);
    }

    @Test
    void moneyRoundsWholeRupeesAndMetaReconciles() {
        String text = Salary24qExport.build("2026-27", 2, null,
                List.of(deductee("E", null, "1000.49", "100.50", 2026, 7)),
                List.of(challan("b", "s", "2026-07-01", "500.49", "0.50")));

        // 100.50 -> 101 (half-up), 500.49 -> 500, 0.50 -> 1; meta sums rendered values.
        assertThat(text).contains("D|E||2026-07|1000|101|");
        assertThat(text).contains("C|b|s|2026-07-01|500|1\r\n");
        assertThat(text).contains("#META|2026-27|2||1|1|101|500|1\r\n");
    }

    @Test
    void zeroGrossRateRendersZero() {
        String text = Salary24qExport.build("2026-27", 2, null,
                List.of(deductee("E", null, "0", "250", 2026, 7)), List.of());

        assertThat(text).contains("D|E||2026-07|0|250|0\r\n");
    }

    @Test
    void totalsExposeCountsAndSums() {
        Salary24qExport.Totals totals = Salary24qExport.totals(
                List.of(deductee("E", null, "100", "10", 2026, 7)),
                List.of(challan("b", "s", "2026-07-01", "5", "1")));

        assertThat(totals.deducteeCount()).isEqualTo(1);
        assertThat(totals.challanCount()).isEqualTo(1);
        assertThat(totals.totalTdsDeducted()).isEqualByComparingTo("10");
        assertThat(totals.totalChallanAmount()).isEqualByComparingTo("5");
        assertThat(totals.totalInterest()).isEqualByComparingTo("1");
    }
}
