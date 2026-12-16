package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Contractor 26Q text builder (Wave BN round-3/V3): renders one FY quarter's
 * contractor-TDS deductee entries and challan deposits as delimited text. Pure
 * and deterministic — the caller (see {@code ContractorTdsServiceImpl}) maps
 * persisted contractor payslips + contractor masters + the challan register
 * into {@link DeducteeRow}s / {@link ChallanRow}s; this class only formats.
 *
 * <p><b>FORMAT UNCERTAINTY — read before filing use.</b> This is a
 * <em>WorkZenHR-shaped</em> export, <b>NOT a verified FVU/NSDL 26Q file</b>:
 * it follows the same honesty pattern as {@link StatutoryExportEcr} and the
 * salary {@code TdsReturnService} (whose javadoc states FVU/NSDL file
 * generation is not implemented there either — the salary annexure surface is
 * a CSV summary, {@code TdsReturnController}/{@code PayrollCsv}). No verified
 * 26Q layout, header record, validation rules or TAN/deductor block exist in
 * this repository, so nothing here may be uploaded to TRACES/NSDL as-is; a CA
 * must transform + validate it against the current FVU specification first.
 * The first line of every file ({@link #NOTICE_LINE}) says exactly that.</p>
 *
 * <ul>
 *   <li><b>Delimiter:</b> a parameter ({@link #build(String, int, List, List, String)});
 *       the default {@link #DEFAULT_DELIMITER} is {@code |}. There is no 26Q/FVU
 *       delimiter precedent in this codebase to reuse (the salary annexure
 *       export is comma CSV, which would collide with free-text names), so
 *       {@code |} is WorkZenHR's documented choice, not a claimed FVU
 *       convention. A {@code null}/blank delimiter falls back to the default.</li>
 *   <li><b>Field order</b> is the best-evidenced 26Q shape (deductee entry, then
 *       challan) pinned by {@code Contractor26qExportTest} goldens as
 *       <em>our documented shape</em> — see below. The {@code section} field
 *       carries the contractor profile label ({@code TECHNICAL_194J} /
 *       {@code PROFESSIONAL_194J} / {@code NONE}) verbatim; mapping it to an
 *       FVU section code is the filer's job, not this builder's.</li>
 * </ul>
 *
 * <p><b>File shape</b> (CRLF-terminated lines):</p>
 * <ol>
 *   <li>Notice line ({@link #NOTICE_LINE}) — never delimited, always first, so
 *       the file self-identifies as unverified even after a delimiter change.</li>
 *   <li>Metadata line: {@code #META} + FY label + quarter + deductee count +
 *       challan count + total TDS deducted + total challan principal +
 *       total interest (whole rupees; totals are the sums of the rendered
 *       whole-rupee row values, so the header always reconciles to the lines
 *       below it).</li>
 *   <li>One {@code D} line per deductee entry: name, PAN (upper-cased), section,
 *       period {@code YYYY-MM}, amount paid (= payslip gross — the amount paid/
 *       credited before deductions in the contractor model), TDS deducted, and
 *       rate applied as a percent ({@code 0.02} → {@code 2}).</li>
 *   <li>One {@code C} line per challan: BSR code, challan serial, deposit date
 *       ({@code YYYY-MM-DD}), amount (principal), interest.</li>
 * </ol>
 *
 * <p><b>Money</b> is whole rupees via the engine {@code round} semantics
 * ({@link StatutoryExportSupport#wholeRupees}, ties away from zero for the
 * non-negative amounts here); {@code null} amounts render {@code 0}. Free text
 * is sanitised like ECR ({@link StatutoryExportSupport#ecrText}): this format
 * has no quoting, so delimiter occurrences and line breaks become spaces.
 * Lines are sorted stably — deductees by period, then PAN, then name;
 * challans by date, then serial, then BSR — so identical inputs always produce
 * byte-identical files.</p>
 *
 * <p><b>Empty quarter:</b> notice + metadata only (counts and totals zero),
 * never the empty string — unlike ECR (which has no header identity to emit),
 * a 26Q file must still name its FY/quarter.</p>
 */
public final class Contractor26qExport {

    /** Default field delimiter — WorkZenHR's documented choice, see class javadoc. Configurable per call. */
    public static final String DEFAULT_DELIMITER = "|";

    /** First line of every file: the unverified-format warning, never delimited. */
    public static final String NOTICE_LINE =
            "# WorkZenHR 26Q-shaped export - NOT a verified FVU/NSDL 26Q file; transform and validate before filing";

    private Contractor26qExport() {
    }

    /**
     * One deductee (contractor) TDS entry for the quarter. {@code amountPaid}
     * is the payslip gross (amount paid/credited), {@code rateApplied} the
     * fraction snapshot on the payslip ({@code 0.02} = 2%), and
     * {@code periodYear}/{@code periodMonth} the payslip calendar period.
     */
    public record DeducteeRow(
            String contractorName,
            String pan,
            String section,
            BigDecimal amountPaid,
            BigDecimal tds,
            BigDecimal rateApplied,
            Integer periodYear,
            Integer periodMonth) {

        /** Convenience factory without a section label (renders an empty section field). */
        public static DeducteeRow of(String contractorName, String pan,
                                     BigDecimal amountPaid, BigDecimal tds, BigDecimal rateApplied,
                                     Integer periodYear, Integer periodMonth) {
            return new DeducteeRow(contractorName, pan, null, amountPaid, tds, rateApplied,
                    periodYear, periodMonth);
        }
    }

    /** One challan deposit row (BSR, serial, date, principal, interest). */
    public record ChallanRow(
            String bsrCode,
            String challanSerial,
            LocalDate challanDate,
            BigDecimal amount,
            BigDecimal interest) {
    }

    /** Whole-rupee column sums over the rows actually emitted (meta-line values). */
    public record Totals(
            int deducteeCount,
            int challanCount,
            BigDecimal totalTdsDeducted,
            BigDecimal totalChallanAmount,
            BigDecimal totalInterest) {
    }

    /** Builds with the {@link #DEFAULT_DELIMITER}. */
    public static String build(String fyLabel, int quarter,
                               List<DeducteeRow> deductees, List<ChallanRow> challans) {
        return build(fyLabel, quarter, deductees, challans, DEFAULT_DELIMITER);
    }

    /**
     * Builds the 26Q-shaped text. A {@code null}/blank delimiter falls back to
     * {@link #DEFAULT_DELIMITER}; {@code null} lists/entries are skipped; an
     * empty quarter yields notice + metadata lines only.
     */
    public static String build(String fyLabel, int quarter,
                               List<DeducteeRow> deductees, List<ChallanRow> challans,
                               String delimiter) {
        String delim = delimiter == null || delimiter.isBlank() ? DEFAULT_DELIMITER : delimiter;
        List<DeducteeRow> deducteeRows = sortedDeductees(deductees);
        List<ChallanRow> challanRows = sortedChallans(challans);
        Totals totals = totalsOf(deducteeRows, challanRows);

        StringBuilder out = new StringBuilder();
        out.append(NOTICE_LINE).append("\r\n");
        out.append(String.join(delim, List.of(
                "#META",
                StatutoryExportSupport.ecrText(fyLabel, delim),
                String.valueOf(quarter),
                String.valueOf(totals.deducteeCount()),
                String.valueOf(totals.challanCount()),
                StatutoryExportSupport.wholeRupees(totals.totalTdsDeducted()),
                StatutoryExportSupport.wholeRupees(totals.totalChallanAmount()),
                StatutoryExportSupport.wholeRupees(totals.totalInterest())))).append("\r\n");

        for (DeducteeRow row : deducteeRows) {
            out.append(String.join(delim, List.of(
                    "D",
                    StatutoryExportSupport.ecrText(row.contractorName(), delim),
                    StatutoryExportSupport.ecrText(panUpper(row.pan()), delim),
                    StatutoryExportSupport.ecrText(row.section(), delim),
                    periodText(row),
                    StatutoryExportSupport.wholeRupees(row.amountPaid()),
                    StatutoryExportSupport.wholeRupees(row.tds()),
                    ratePercent(row.rateApplied())))).append("\r\n");
        }

        for (ChallanRow row : challanRows) {
            out.append(String.join(delim, List.of(
                    "C",
                    StatutoryExportSupport.ecrText(row.bsrCode(), delim),
                    StatutoryExportSupport.ecrText(row.challanSerial(), delim),
                    row.challanDate() == null ? "" : row.challanDate().toString(),
                    StatutoryExportSupport.wholeRupees(row.amount()),
                    StatutoryExportSupport.wholeRupees(row.interest())))).append("\r\n");
        }
        return out.toString();
    }

    /** Whole-rupee sums over the non-null rows (same row set {@link #build} emits). */
    public static Totals totals(List<DeducteeRow> deductees, List<ChallanRow> challans) {
        return totalsOf(sortedDeductees(deductees), sortedChallans(challans));
    }

    private static Totals totalsOf(List<DeducteeRow> deductees, List<ChallanRow> challans) {
        BigDecimal deducted = BigDecimal.ZERO;
        for (DeducteeRow row : deductees) {
            deducted = deducted.add(PayrollEngineShared.round(PayrollEngineShared.orZero(row.tds())));
        }
        BigDecimal deposited = BigDecimal.ZERO;
        BigDecimal interest = BigDecimal.ZERO;
        for (ChallanRow row : challans) {
            deposited = deposited.add(PayrollEngineShared.round(PayrollEngineShared.orZero(row.amount())));
            interest = interest.add(PayrollEngineShared.round(PayrollEngineShared.orZero(row.interest())));
        }
        return new Totals(deductees.size(), challans.size(), deducted, deposited, interest);
    }

    /** {@code YYYY-MM} from the payslip period; empty when either part is missing (rendered, never dropped). */
    private static String periodText(DeducteeRow row) {
        if (row.periodYear() == null || row.periodMonth() == null) {
            return "";
        }
        return String.format(Locale.ROOT, "%04d-%02d", row.periodYear(), row.periodMonth());
    }

    /** Rate fraction as a percent cell: {@code 0.02} → {@code 2}, {@code 0.025} → {@code 2.5}, null/0 → {@code 0}. */
    private static String ratePercent(BigDecimal rate) {
        BigDecimal pct = PayrollEngineShared.orZero(rate).multiply(BigDecimal.valueOf(100));
        return pct.signum() == 0 ? "0" : pct.stripTrailingZeros().toPlainString();
    }

    private static String panUpper(String pan) {
        return pan == null ? "" : pan.trim().toUpperCase(Locale.ROOT);
    }

    private static List<DeducteeRow> sortedDeductees(List<DeducteeRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<DeducteeRow> copy = new ArrayList<>();
        for (DeducteeRow row : rows) {
            if (row != null) {
                copy.add(row);
            }
        }
        copy.sort(Comparator
                .comparing((DeducteeRow r) -> r.periodYear(), Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(r -> r.periodMonth(), Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(r -> panUpper(r.pan()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.contractorName()),
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.section())));
        return copy;
    }

    private static List<ChallanRow> sortedChallans(List<ChallanRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<ChallanRow> copy = new ArrayList<>();
        for (ChallanRow row : rows) {
            if (row != null) {
                copy.add(row);
            }
        }
        copy.sort(Comparator
                .comparing((ChallanRow r) -> r.challanDate(), Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.challanSerial()))
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.bsrCode()))
                .thenComparing(r -> PayrollEngineShared.orZero(r.amount())));
        return copy;
    }
}
