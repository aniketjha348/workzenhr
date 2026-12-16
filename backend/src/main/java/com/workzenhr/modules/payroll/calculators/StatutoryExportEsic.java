package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * ESIC return / MC-sheet CSV builder: one row per insured employee for a
 * payroll period (the run-level period is the caller's filter; rows carry no
 * period column). Pure and deterministic — the caller maps persisted
 * {@code Payslip} buckets ({@code esiWages}, {@code esiEmployee},
 * {@code employerEsi}) plus employee identity ({@code esiNumber}) into
 * {@link EsicRow}s; this class only formats.
 *
 * <p>Shape (CRLF-terminated, RFC-4180 quoting as in {@code PayrollCsv},
 * sorted stably by ESI number, then employee code, then name):</p>
 * <pre>
 * esiNumber,employeeCode,employeeName,esiWages,esiEmployee,employerEsi,totalContribution
 * </pre>
 *
 * <p><b>Money:</b> paise-rounded ({@code round2}) plain strings, {@code null}
 * renders {@code 0.00}. {@code totalContribution} is derived per row as
 * {@code esiEmployee + employerEsi}. Empty/{@code null} input yields the
 * header row only. This is WorkZenHR's MC/return-style sheet, <em>not</em> a
 * verified ESIC-portal upload format — the ESIC challan/return upload shape
 * needs professional confirmation before live filing, exactly like the ECR
 * delimiter caveat in {@link StatutoryExportEcr}.</p>
 */
public final class StatutoryExportEsic {

    /** Header row text (without terminator). */
    public static final String HEADER =
            "esiNumber,employeeCode,employeeName,esiWages,esiEmployee,employerEsi,totalContribution";

    private StatutoryExportEsic() {
    }

    /**
     * One employee's ESIC input row. Wage/contribution fields reuse
     * {@code Payslip} names; identity fields ({@code esiNumber},
     * {@code employeeCode}, {@code employeeName}) come from the employees
     * module at wiring time.
     */
    public record EsicRow(
            String esiNumber,
            String employeeCode,
            String employeeName,
            BigDecimal esiWages,
            BigDecimal esiEmployee,
            BigDecimal employerEsi) {
    }

    /** Column sums over the rows actually emitted. */
    public record EsicTotals(
            int employeeCount,
            BigDecimal esiWages,
            BigDecimal esiEmployee,
            BigDecimal employerEsi,
            BigDecimal totalContribution) {
    }

    /** Builds the CSV (header + one row per non-null entry). */
    public static String build(List<EsicRow> rows) {
        StringBuilder out = new StringBuilder();
        StatutoryExportSupport.csvRow(out,
                "esiNumber", "employeeCode", "employeeName", "esiWages", "esiEmployee",
                "employerEsi", "totalContribution");
        for (EsicRow row : sorted(rows)) {
            StatutoryExportSupport.csvRow(out,
                    row.esiNumber(),
                    row.employeeCode(),
                    row.employeeName(),
                    StatutoryExportSupport.money(row.esiWages()),
                    StatutoryExportSupport.money(row.esiEmployee()),
                    StatutoryExportSupport.money(row.employerEsi()),
                    StatutoryExportSupport.money(totalContribution(row)));
        }
        return out.toString();
    }

    /** Employee + employer contribution for one row (null row/fields count as 0). */
    public static BigDecimal totalContribution(EsicRow row) {
        if (row == null) {
            return BigDecimal.ZERO;
        }
        return ChapterVIACalculator.round2(PayrollEngineShared.orZero(row.esiEmployee())
                .add(PayrollEngineShared.orZero(row.employerEsi())));
    }

    /** Paise-rounded column sums over the non-null rows (same row set {@link #build} emits). */
    public static EsicTotals totals(List<EsicRow> rows) {
        BigDecimal esiWages = BigDecimal.ZERO;
        BigDecimal esiEmployee = BigDecimal.ZERO;
        BigDecimal employerEsi = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        for (EsicRow row : sorted(rows)) {
            count++;
            esiWages = esiWages.add(PayrollEngineShared.orZero(row.esiWages()));
            esiEmployee = esiEmployee.add(PayrollEngineShared.orZero(row.esiEmployee()));
            employerEsi = employerEsi.add(PayrollEngineShared.orZero(row.employerEsi()));
            total = total.add(totalContribution(row));
        }
        return new EsicTotals(count,
                ChapterVIACalculator.round2(esiWages), ChapterVIACalculator.round2(esiEmployee),
                ChapterVIACalculator.round2(employerEsi), ChapterVIACalculator.round2(total));
    }

    private static List<EsicRow> sorted(List<EsicRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<EsicRow> copy = new ArrayList<>();
        for (EsicRow row : rows) {
            if (row != null) {
                copy.add(row);
            }
        }
        copy.sort(Comparator
                .comparing((EsicRow r) -> StatutoryExportSupport.trimToEmpty(r.esiNumber()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.employeeCode()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.employeeName())));
        return copy;
    }
}
