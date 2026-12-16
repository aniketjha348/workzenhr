package com.workzenhr.modules.payroll.calculators;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of {@code financial-year.ts} (Apr–Mar financial-year helpers).
 * Method names mirror the TS functions semantically (Java camelCase is unchanged
 * for these names except where noted). All functions are pure.
 */
public final class FinancialYear {

    /** Calendar year/month pair returned by {@link #fyMonthsBefore}. */
    public record YearMonth(int year, int month) {
    }

    private FinancialYear() {
    }

    /** TS {@code currentFinancialYear(d = new Date())}. */
    public static String currentFinancialYear(LocalDate date) {
        int y = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        return fyLabel(y);
    }

    public static String currentFinancialYear() {
        return currentFinancialYear(LocalDate.now());
    }

    /** TS {@code financialYearOf(year, month)} — month is 1–12. */
    public static String financialYearOf(int year, int month) {
        return fyLabel(fyStartYear(year, month));
    }

    /** TS {@code currentQuarter(d = new Date())} — FY quarters: Apr–Jun=1, Jul–Sep=2, Oct–Dec=3, Jan–Mar=4. */
    public static int currentQuarter(LocalDate date) {
        int m = date.getMonthValue();
        if (m >= 4 && m <= 6) {
            return 1;
        }
        if (m >= 7 && m <= 9) {
            return 2;
        }
        if (m >= 10 && m <= 12) {
            return 3;
        }
        return 4;
    }

    public static int currentQuarter() {
        return currentQuarter(LocalDate.now());
    }

    /** TS {@code fyMonthIndex(month)}: position inside the FY, Apr=1 … Mar=12. */
    public static int fyMonthIndex(int month) {
        return month >= 4 ? month - 3 : month + 9;
    }

    /** TS {@code fyStartYear(year, month)}: calendar year in which the FY starts. */
    public static int fyStartYear(int year, int month) {
        return month >= 4 ? year : year - 1;
    }

    /** TS {@code fyMonthsBefore(year, month)}: calendar months of the FY preceding year/month, oldest first. */
    public static List<YearMonth> fyMonthsBefore(int year, int month) {
        int start = fyStartYear(year, month);
        List<YearMonth> out = new ArrayList<>();
        for (int i = 1; i < fyMonthIndex(month); i++) {
            int m = i + 3 <= 12 ? i + 3 : i - 9;
            out.add(new YearMonth(m >= 4 ? start : start + 1, m));
        }
        return List.copyOf(out);
    }

    /**
     * TS {@code remainingMonthsInFy(year, month, exitDate?)}: months left in the FY
     * including the current one, capped by an exit date inside the same FY.
     * Always at least 1. The String overload mirrors TS exactly (a malformed or
     * non-finite exit date is ignored).
     */
    public static int remainingMonthsInFy(int year, int month, String exitDate) {
        int start = fyStartYear(year, month);
        int elapsed = fyMonthIndex(month) - 1;
        int remaining = 12 - elapsed;
        if (exitDate != null) {
            // TS: const [ey, em] = exitDate.split("-").map(Number);
            // Number("") === 0, Number("abc") === NaN in JS; Java mirrors the
            // finite checks below with a strict parse (unparseable => ignored).
            String[] parts = exitDate.split("-");
            Integer ey = parseIntOrNull(parts.length > 0 ? parts[0] : null);
            Integer em = parseIntOrNull(parts.length > 1 ? parts[1] : null);
            if (ey != null && em != null && fyStartYear(ey, em) == start) {
                remaining = Math.min(remaining, fyMonthIndex(em) - elapsed);
            }
        }
        return Math.max(1, Math.min(12, remaining));
    }

    /** Convenience overload of {@link #remainingMonthsInFy(int, int, String)}. */
    public static int remainingMonthsInFy(int year, int month, LocalDate exitDate) {
        return remainingMonthsInFy(year, month, exitDate == null ? null : exitDate.toString());
    }

    private static Integer parseIntOrNull(String s) {
        if (s == null) {
            return null;
        }
        // JS Number(" 2026 ") trims; trim to match common inputs. Number("")===0 in
        // JS, but an empty segment here (leading "-") is degenerate; TS users pass
        // ISO dates, so treating empty as unparseable only affects malformed input.
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(t);
        } catch (NumberFormatException e) {
            try {
                double d = Double.parseDouble(t);
                return Double.isFinite(d) && d == Math.rint(d) ? (int) d : null;
            } catch (NumberFormatException e2) {
                return null;
            }
        }
    }

    /** TS: `${start}-${String(start + 1).slice(2)}` — literal slice(2) of the decimal string. */
    private static String fyLabel(int start) {
        String next = String.valueOf(start + 1);
        String yy = next.length() > 2 ? next.substring(2) : next;
        return start + "-" + yy;
    }
}
