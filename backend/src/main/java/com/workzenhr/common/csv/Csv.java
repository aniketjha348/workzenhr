package com.workzenhr.common.csv;

import java.util.regex.Pattern;

/**
 * Single canonical CSV cell escaper shared by the employee export and every
 * payroll/statutory export (was duplicated three times before):
 *
 * <ul>
 *   <li><b>Formula-injection neutralization</b> — a text cell that begins
 *       with {@code = + - @ |} (after leading whitespace) or with a tab/CR is
 *       prefixed with {@code '} so Excel/Sheets never evaluate user-supplied
 *       text (names, codes, GL account names, reviewer emails) as a formula.
 *       Plain numeric strings ({@code -1250.50}, {@code 0}) and non-text
 *       values are never rewritten, so negative amounts stay
 *       machine-readable.</li>
 *   <li><b>RFC-4180 quoting</b> — cells containing a comma, quote, CR or LF
 *       are wrapped in double quotes with embedded quotes doubled.</li>
 * </ul>
 */
public final class Csv {

    private static final Pattern PLAIN_NUMBER = Pattern.compile("^-?\\d+(\\.\\d+)?$");

    private Csv() {
    }

    /** Escape a cell whose content is text (neutralization applies). */
    public static String escape(String value) {
        return escape(value, true);
    }

    /**
     * Escape a CSV cell.
     *
     * @param value        cell text ({@code null} renders empty)
     * @param isStringCell false for machine-formatted numeric cells where
     *                     neutralization never applies (they are already
     *                     restricted to plain numbers by callers)
     */
    public static String escape(String value, boolean isStringCell) {
        String text = value == null ? "" : value;
        if (isStringCell && needsFormulaNeutralization(text)) {
            text = "'" + text;
        }
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    private static boolean needsFormulaNeutralization(String text) {
        if (text.isEmpty() || PLAIN_NUMBER.matcher(text).matches()) {
            return false;
        }
        char first = text.charAt(0);
        if (first == '\t' || first == '\r') {
            return true;
        }
        String trimmed = text.stripLeading();
        if (trimmed.isEmpty()) {
            return false;
        }
        char head = trimmed.charAt(0);
        return head == '=' || head == '+' || head == '-' || head == '@' || head == '|';
    }
}
