package com.workzenhr.modules.payroll.api;

import java.util.List;

/**
 * Minimal RFC-4180 CSV writer for the payroll export endpoints (bank advice,
 * tax declarations, TDS Annexure I). Values are quoted only when they contain a
 * comma, quote or newline; {@code null} renders as an empty cell.
 */
final class PayrollCsv {

    private PayrollCsv() {
    }

    /** Header row + one row per entry, CRLF-terminated like spreadsheet exports. */
    static String toCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder out = new StringBuilder();
        appendRow(out, headers);
        if (rows != null) {
            for (List<Object> row : rows) {
                appendRow(out, row);
            }
        }
        return out.toString();
    }

    private static void appendRow(StringBuilder out, List<?> cells) {
        if (cells != null) {
            for (int i = 0; i < cells.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                out.append(cell(cells.get(i)));
            }
        }
        out.append("\r\n");
    }

    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        boolean needsQuotes = text.indexOf(',') >= 0
                || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0
                || text.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}
