package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Professional Tax (PT) statement CSV builders: a per-employee statement
 * ({@link #build}) and a per-state/per-period summary ({@link #buildSummary}).
 * Pure and deterministic — the caller maps persisted {@code Payslip} buckets
 * ({@code gross}, {@code professionalTax}) plus the employee's work state and
 * the run period into {@link PtRow}s; this class only formats and groups.
 *
 * <p>Statement shape (CRLF-terminated, RFC-4180 quoting as in {@code PayrollCsv},
 * sorted stably by state, period, employee code, then name):</p>
 * <pre>
 * employeeCode,employeeName,state,gross,professionalTax,period
 * </pre>
 * <p>where {@code period} renders {@code YYYY-MM} (month zero-padded).</p>
 *
 * <p>Summary shape (one row per state+period group, same group ordering):</p>
 * <pre>
 * state,period,employeeCount,gross,professionalTax
 * </pre>
 *
 * <p><b>Money:</b> paise-rounded ({@code round2}) plain strings, {@code null}
 * renders {@code 0.00}; a state's PT is jurisdiction data (rule packs), so this
 * builder performs no slab arithmetic. Empty/{@code null} input yields the
 * header row only. Period month/year are rendered as supplied — validity
 * (month 1..12) is the caller's contract, as with the run period itself.</p>
 */
public final class StatutoryExportPt {

    /** Statement header row text (without terminator). */
    public static final String HEADER =
            "employeeCode,employeeName,state,gross,professionalTax,period";

    /** Summary header row text (without terminator). */
    public static final String SUMMARY_HEADER =
            "state,period,employeeCount,gross,professionalTax";

    private StatutoryExportPt() {
    }

    /**
     * One employee's PT input row. {@code gross}/{@code professionalTax} reuse
     * {@code Payslip} names; {@code state} is the employee work-state code the
     * statement groups by; period is the payroll run's calendar year/month.
     */
    public record PtRow(
            String employeeCode,
            String employeeName,
            String state,
            BigDecimal gross,
            BigDecimal professionalTax,
            int periodMonth,
            int periodYear) {
    }

    /** Renders a row period as {@code YYYY-MM} (month zero-padded to two digits). */
    public static String period(PtRow row) {
        return row == null ? "" : period(row.periodYear(), row.periodMonth());
    }

    /** Renders a calendar period as {@code YYYY-MM}. */
    public static String period(int year, int month) {
        String mm = month < 10 ? "0" + month : String.valueOf(month);
        return year + "-" + mm;
    }

    /** Builds the per-employee PT statement CSV (header + one row per non-null entry). */
    public static String build(List<PtRow> rows) {
        StringBuilder out = new StringBuilder();
        StatutoryExportSupport.csvRow(out,
                "employeeCode", "employeeName", "state", "gross", "professionalTax", "period");
        for (PtRow row : sorted(rows)) {
            StatutoryExportSupport.csvRow(out,
                    row.employeeCode(),
                    row.employeeName(),
                    row.state(),
                    StatutoryExportSupport.money(row.gross()),
                    StatutoryExportSupport.money(row.professionalTax()),
                    period(row));
        }
        return out.toString();
    }

    /**
     * Builds the per-state/per-period PT summary CSV: employee count and
     * paise-rounded gross/PT sums per {@code (state, YYYY-MM)} group, groups in
     * state-then-period order.
     */
    public static String buildSummary(List<PtRow> rows) {
        StringBuilder out = new StringBuilder();
        StatutoryExportSupport.csvRow(out,
                "state", "period", "employeeCount", "gross", "professionalTax");

        record GroupKey(String state, String period) implements Comparable<GroupKey> {
            @Override
            public int compareTo(GroupKey other) {
                int byState = state.compareTo(other.state);
                return byState != 0 ? byState : period.compareTo(other.period);
            }
        }
        Map<GroupKey, List<PtRow>> groups = new TreeMap<>();
        for (PtRow row : sorted(rows)) {
            GroupKey key = new GroupKey(StatutoryExportSupport.trimToEmpty(row.state()), period(row));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        for (Map.Entry<GroupKey, List<PtRow>> entry : groups.entrySet()) {
            BigDecimal gross = BigDecimal.ZERO;
            BigDecimal pt = BigDecimal.ZERO;
            for (PtRow row : entry.getValue()) {
                gross = gross.add(PayrollEngineShared.orZero(row.gross()));
                pt = pt.add(PayrollEngineShared.orZero(row.professionalTax()));
            }
            StatutoryExportSupport.csvRow(out,
                    entry.getKey().state(),
                    entry.getKey().period(),
                    String.valueOf(entry.getValue().size()),
                    StatutoryExportSupport.money(gross),
                    StatutoryExportSupport.money(pt));
        }
        return out.toString();
    }

    private static List<PtRow> sorted(List<PtRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<PtRow> copy = new ArrayList<>();
        for (PtRow row : rows) {
            if (row != null) {
                copy.add(row);
            }
        }
        copy.sort(Comparator
                .comparing((PtRow r) -> StatutoryExportSupport.trimToEmpty(r.state()))
                .thenComparing(r -> period(r))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.employeeCode()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.employeeName())));
        return copy;
    }
}
