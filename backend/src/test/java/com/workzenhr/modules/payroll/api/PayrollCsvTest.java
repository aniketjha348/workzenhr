package com.workzenhr.modules.payroll.api;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PayrollCsvTest {

    @Test
    void writesHeaderAndRowsWithCrlf() {
        String csv = PayrollCsv.toCsv(List.of("a", "b"),
                List.of(List.of("1", "2"), List.of("3", "4")));
        assertEquals("a,b\r\n1,2\r\n3,4\r\n", csv);
    }

    @Test
    void quotesCommasQuotesAndNewlines() {
        String csv = PayrollCsv.toCsv(List.of("name"),
                List.of(List.of("Rao, Asha"), List.of("say \"hi\""), List.of("line1\nline2")));
        assertEquals("name\r\n\"Rao, Asha\"\r\n\"say \"\"hi\"\"\"\r\n\"line1\nline2\"\r\n", csv);
    }

    @Test
    void nullsBecomeEmptyCells() {
        String csv = PayrollCsv.toCsv(List.of("a", "b", "c"),
                List.of(java.util.Arrays.asList("x", null, "z")));
        assertEquals("a,b,c\r\nx,,z\r\n", csv);
    }

    @Test
    void headerOnlyWhenNoRows() {
        assertEquals("a,b\r\n", PayrollCsv.toCsv(List.of("a", "b"), null));
    }

    @Test
    void stringCellsThatLookLikeFormulasAreNeutralized() {
        String csv = PayrollCsv.toCsv(List.of("name"),
                List.of(
                        List.of("=HYPERLINK(\"http://evil\",\"x\")"),
                        List.of("+1+1"),
                        List.of("-cmd|' /C calc'!A0"),
                        List.of("@SUM(A1)"),
                        List.of("  =1+1")));
        assertEquals("name\r\n"
                        + "\"'=HYPERLINK(\"\"http://evil\"\",\"\"x\"\")\"\r\n"
                        + "'+1+1\r\n"
                        + "'-cmd|' /C calc'!A0\r\n"
                        + "'@SUM(A1)\r\n"
                        + "'  =1+1\r\n",
                csv);
    }

    @Test
    void numericCellsAreNeverRewritten() {
        // Negative numbers and BigDecimal values stay machine-readable.
        String csv = PayrollCsv.toCsv(List.of("amount"),
                List.of(List.of("-1250.50"), List.of(new java.math.BigDecimal("-42.00")), List.of("0")));
        assertEquals("amount\r\n-1250.50\r\n-42.00\r\n0\r\n", csv);
    }
}
