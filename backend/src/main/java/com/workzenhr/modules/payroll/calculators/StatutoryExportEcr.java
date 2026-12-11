package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * EPF Electronic Challan-cum-Return (ECR) text builder: one delimited line per
 * employee, no header row. Pure and deterministic — the caller (a future service
 * wiring) maps persisted {@code Payslip} buckets plus employee identity
 * (UAN/PF number) into {@link EcrRow}s; this class only formats.
 *
 * <p><b>FORMAT UNCERTAINTY — read before live use.</b> The ECR delimiter/format
 * was flagged UNCERTAIN in the source inventory ({@code docs/modules/payroll.md}
 * #27: "ECR 2.0 ({@code #~#} delimiter — flagged UNCERTAIN in source)";
 * {@code docs/domain/PAYROLL_ENGINE.md} §8.2: "{@code #~#} vs {@code ||}").
 * This builder therefore does <em>not</em> claim an official EPFO format:</p>
 * <ul>
 *   <li>The delimiter is a parameter ({@link #build(List, String)}); the default
 *       {@link #DEFAULT_DELIMITER} is {@code #~#}, the delimiter the TS source
 *       used, pending professional/EPFO confirmation. {@code ||} is the other
 *       candidate the source docs name.</li>
 *   <li>The 12-field order below is the best-evidenced ECR 2.0 order
 *       (UAN, member name, gross/EPF/EPS/EDLI wages, EE/EPS/ER/EDLI
 *       contributions, NCP days, ref code) and is pinned by
 *       {@code StatutoryExportEcrTest} golden strings as <em>WorkZenHR's
 *       documented shape</em>, not as a verified EPFO upload file.</li>
 * </ul>
 *
 * <p>Field order per line:</p>
 * <ol>
 *   <li>Identifier: UAN, falling back to PF number when UAN is blank
 *       (UAN is the ECR 2.0 key; the PF-number fallback is the legacy shape).</li>
 *   <li>Member name (free text sanitised — ECR has no quoting).</li>
 *   <li>Gross wages; 4. EPF wages ({@code pfWages}); 5. EPS wages ({@code epsWages});
 *       6. EDLI wages ({@code edliWages}, defaulting to {@code epsWages} — the
 *       engine computes EDLI on the EPS-capped wage).</li>
 *   <li>EPF contribution, employee share ({@code pfEmployee});
 *       8. EPS contribution, employer diversion ({@code epsContribution});
 *       9. EPF contribution, employer share net of EPS
 *       ({@code employerPf − epsContribution} — the EPS share is a diversion
 *       of total employer PF, not an addition, per {@code PayrollEngineCore});
 *       10. EDLI contribution (the persisted {@code Payslip.edli} amount).</li>
 *   <li>NCP days = {@code workingDays − paidDays}, floored at 0.</li>
 *   <li>Ref code ({@code refCode}, empty by default; the delimiter is still
 *       emitted so the line always carries 12 fields).</li>
 * </ol>
 *
 * <p><b>Money:</b> whole rupees via the engine {@code round} semantics
 * ({@link StatutoryExportSupport#wholeRupees}); persisted payslip amounts are
 * already whole rupees, so this only normalises scale. {@code null} amounts
 * render {@code 0}. Lines are CRLF-terminated; empty/{@code null} input yields
 * the empty string (ECR has no header to emit). Output is sorted stably by
 * identifier, then member name, then PF number, so identical inputs always
 * produce byte-identical files.</p>
 *
 * <p><b>EPS split:</b> {@code Payslip} does not persist an EPS-contribution
 * bucket, so {@code epsContribution} must be supplied by the caller (computed
 * at wiring time from the rule pack, e.g. the engine's EPS diversion on
 * {@code epsWages}). {@code null} means "no split": the EPS field renders
 * {@code 0} and the full {@code employerPf} lands in field 9.</p>
 */
public final class StatutoryExportEcr {

    /** Default field delimiter — UNCERTAIN, see class javadoc. Configurable per call. */
    public static final String DEFAULT_DELIMITER = "#~#";

    private StatutoryExportEcr() {
    }

    /**
     * One employee's ECR input row. Money/day fields reuse {@code Payslip} names
     * ({@code gross, pfWages, epsWages, pfEmployee, employerPf, edli, paidDays});
     * {@code edliWages}, {@code epsContribution} and identity fields are the
     * export-only inputs a {@code Payslip} cannot supply (see class javadoc).
     * {@code workingDays} is the run calendar basis ({@code Payslip.workingDays}).
     */
    public record EcrRow(
            String uan,
            String pfNumber,
            String employeeName,
            BigDecimal gross,
            BigDecimal pfWages,
            BigDecimal epsWages,
            BigDecimal edliWages,
            BigDecimal pfEmployee,
            BigDecimal employerPf,
            BigDecimal epsContribution,
            BigDecimal edli,
            BigDecimal paidDays,
            Integer workingDays,
            String refCode) {

        /** Convenience factory: EDLI wages default (null → derived from epsWages at build time) and ref code empty. */
        public static EcrRow of(String uan, String pfNumber, String employeeName,
                                BigDecimal gross, BigDecimal pfWages, BigDecimal epsWages,
                                BigDecimal pfEmployee, BigDecimal employerPf, BigDecimal epsContribution,
                                BigDecimal edli, BigDecimal paidDays, Integer workingDays) {
            return new EcrRow(uan, pfNumber, employeeName, gross, pfWages, epsWages, null,
                    pfEmployee, employerPf, epsContribution, edli, paidDays, workingDays, null);
        }
    }

    /** Column sums over the rows actually emitted (employer PF shown both total and net of the EPS diversion). */
    public record EcrTotals(
            int employeeCount,
            BigDecimal gross,
            BigDecimal pfWages,
            BigDecimal epsWages,
            BigDecimal pfEmployee,
            BigDecimal epsContribution,
            BigDecimal employerPfNet,
            BigDecimal employerPf,
            BigDecimal edli) {
    }

    /** Builds with the {@link #DEFAULT_DELIMITER}. */
    public static String build(List<EcrRow> rows) {
        return build(rows, DEFAULT_DELIMITER);
    }

    /**
     * Builds the ECR text. A {@code null}/blank delimiter falls back to
     * {@link #DEFAULT_DELIMITER}; {@code null} rows/list entries are skipped;
     * empty input yields {@code ""}.
     */
    public static String build(List<EcrRow> rows, String delimiter) {
        String delim = delimiter == null || delimiter.isBlank() ? DEFAULT_DELIMITER : delimiter;
        StringBuilder out = new StringBuilder();
        for (EcrRow row : sorted(rows)) {
            BigDecimal edliWages = row.edliWages() != null ? row.edliWages() : row.epsWages();
            List<String> fields = List.of(
                    StatutoryExportSupport.ecrText(identifier(row), delim),
                    StatutoryExportSupport.ecrText(row.employeeName(), delim),
                    StatutoryExportSupport.wholeRupees(row.gross()),
                    StatutoryExportSupport.wholeRupees(row.pfWages()),
                    StatutoryExportSupport.wholeRupees(row.epsWages()),
                    StatutoryExportSupport.wholeRupees(edliWages),
                    StatutoryExportSupport.wholeRupees(row.pfEmployee()),
                    StatutoryExportSupport.wholeRupees(row.epsContribution()),
                    StatutoryExportSupport.wholeRupees(employerPfNet(row)),
                    StatutoryExportSupport.wholeRupees(row.edli()),
                    StatutoryExportSupport.days(ncpDays(row)),
                    StatutoryExportSupport.ecrText(row.refCode(), delim));
            out.append(String.join(delim, fields)).append("\r\n");
        }
        return out.toString();
    }

    /** Employer EPF net of the EPS diversion, floored at 0 (a split larger than the total is bad input, not a negative deposit). */
    public static BigDecimal employerPfNet(EcrRow row) {
        if (row == null) {
            return BigDecimal.ZERO;
        }
        return PayrollEngineShared.maxZero(PayrollEngineShared.orZero(row.employerPf())
                .subtract(PayrollEngineShared.orZero(row.epsContribution())));
    }

    /** NCP days = workingDays − paidDays, floored at 0; null workingDays counts as 0. */
    public static BigDecimal ncpDays(EcrRow row) {
        if (row == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal working = BigDecimal.valueOf(row.workingDays() == null ? 0 : row.workingDays());
        return working.subtract(PayrollEngineShared.orZero(row.paidDays())).max(BigDecimal.ZERO);
    }

    /** Paise-rounded column sums over the non-null rows (same row set {@link #build} emits). */
    public static EcrTotals totals(List<EcrRow> rows) {
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal pfWages = BigDecimal.ZERO;
        BigDecimal epsWages = BigDecimal.ZERO;
        BigDecimal pfEmployee = BigDecimal.ZERO;
        BigDecimal epsContribution = BigDecimal.ZERO;
        BigDecimal employerPfNet = BigDecimal.ZERO;
        BigDecimal employerPf = BigDecimal.ZERO;
        BigDecimal edli = BigDecimal.ZERO;
        int count = 0;
        for (EcrRow row : sorted(rows)) {
            count++;
            gross = gross.add(PayrollEngineShared.orZero(row.gross()));
            pfWages = pfWages.add(PayrollEngineShared.orZero(row.pfWages()));
            epsWages = epsWages.add(PayrollEngineShared.orZero(row.epsWages()));
            pfEmployee = pfEmployee.add(PayrollEngineShared.orZero(row.pfEmployee()));
            epsContribution = epsContribution.add(PayrollEngineShared.orZero(row.epsContribution()));
            employerPfNet = employerPfNet.add(employerPfNet(row));
            employerPf = employerPf.add(PayrollEngineShared.orZero(row.employerPf()));
            edli = edli.add(PayrollEngineShared.orZero(row.edli()));
        }
        return new EcrTotals(count,
                ChapterVIACalculator.round2(gross), ChapterVIACalculator.round2(pfWages),
                ChapterVIACalculator.round2(epsWages), ChapterVIACalculator.round2(pfEmployee),
                ChapterVIACalculator.round2(epsContribution), ChapterVIACalculator.round2(employerPfNet),
                ChapterVIACalculator.round2(employerPf), ChapterVIACalculator.round2(edli));
    }

    /** UAN when present, else PF number, else empty (rendered, never silently dropped — the caller owns row inclusion). */
    private static String identifier(EcrRow row) {
        return StatutoryExportSupport.firstNonBlank(row.uan(), row.pfNumber());
    }

    private static List<EcrRow> sorted(List<EcrRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<EcrRow> copy = new ArrayList<>();
        for (EcrRow row : rows) {
            if (row != null) {
                copy.add(row);
            }
        }
        copy.sort(Comparator
                .comparing((EcrRow r) -> StatutoryExportSupport.trimToEmpty(identifier(r)))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.employeeName()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.pfNumber())));
        return copy;
    }
}
