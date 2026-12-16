package com.workzenhr.common.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CsvTest {

    @Test
    void neutralizesFormulaLeadsAfterLeadingWhitespaceAndControlChars() {
        assertEquals("'=1+1", Csv.escape("=1+1"));
        assertEquals("'+1", Csv.escape("+1"));
        assertEquals("'-cmd", Csv.escape("-cmd"));
        assertEquals("'@SUM(A1)", Csv.escape("@SUM(A1)"));
        assertEquals("'|cmd", Csv.escape("|cmd"));
        assertEquals("'  =1+1", Csv.escape("  =1+1"));
        assertEquals("'\t=1", Csv.escape("\t=1"));
        assertEquals("\"'\r=1\"", Csv.escape("\r=1"));
    }

    @Test
    void leavesPlainNumbersAndNonStringCellsUntouched() {
        assertEquals("0", Csv.escape("0"));
        assertEquals("-1250.50", Csv.escape("-1250.50"));
        assertEquals("42", Csv.escape("42", false));
        assertEquals("-cmd", Csv.escape("-cmd", false));
    }

    @Test
    void quotesCommasQuotesAndNewlines() {
        assertEquals("\"Rao, Asha\"", Csv.escape("Rao, Asha"));
        assertEquals("\"say \"\"hi\"\"\"", Csv.escape("say \"hi\""));
        assertEquals("\"a\nb\"", Csv.escape("a\nb"));
        assertEquals("", Csv.escape(null));
    }
}
