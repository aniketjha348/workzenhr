package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;

/**
 * Shared formatting helpers for the statutory-export builders
 * ({@link StatutoryExportEcr}, {@link StatutoryExportEsic}, {@link StatutoryExportPt}).
 * Package-private: formatting only, no calculation of statutory amounts.
 */
final class StatutoryExportSupport {

    private StatutoryExportSupport() {
    }

    /** CSV money cell: paise-rounded ({@code round2}) plain string; {@code null} renders {@code 0.00}. */
    static String money(BigDecimal value) {
        return ChapterVIACalculator.round2(PayrollEngineShared.orZero(value)).toPlainString();
    }

    /** Whole-rupee money cell (ECR fields carry no paise): engine {@code round} semantics; {@code null} renders {@code 0}. */
    static String wholeRupees(BigDecimal value) {
        return PayrollEngineShared.round(PayrollEngineShared.orZero(value)).toPlainString();
    }

    /** Day count cell: paise-rounded then trailing zeros stripped ({@code 30}, {@code 0.5}); {@code null} renders {@code 0}. */
    static String days(BigDecimal value) {
        BigDecimal rounded = ChapterVIACalculator.round2(PayrollEngineShared.orZero(value));
        return rounded.signum() == 0 ? "0" : rounded.stripTrailingZeros().toPlainString();
    }

    /** RFC-4180 cell quoting, mirroring {@code PayrollCsv} in the api package: quote only when needed. */
    static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    /** Appends one CRLF-terminated CSV row (spreadsheet-export convention, as in {@code PayrollCsv}). */
    static void csvRow(StringBuilder out, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(csvCell(cells[i]));
        }
        out.append("\r\n");
    }

    /**
     * ECR free-text sanitiser. The ECR text format has no quoting mechanism, so a
     * field must never contain the delimiter or a line break: delimiter occurrences
     * and CR/LF become spaces, whitespace runs collapse, ends are trimmed.
     * {@code null} renders empty.
     */
    static String ecrText(String value, String delimiter) {
        if (value == null) {
            return "";
        }
        String text = value.replace(delimiter, " ").replace('\r', ' ').replace('\n', ' ');
        return text.trim().replaceAll("\\s+", " ");
    }

    static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    static String firstNonBlank(String first, String second) {
        String a = trimToEmpty(first);
        return !a.isEmpty() ? a : trimToEmpty(second);
    }
}
