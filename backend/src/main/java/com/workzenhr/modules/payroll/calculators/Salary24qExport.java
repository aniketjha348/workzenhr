package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Salary Form 24Q-shaped text builder (Wave BN round-3/W2): renders one FY
 * quarter's salary-TDS deductee entries and challan deposits as delimited
 * text. Pure and deterministic - the caller (see
 * {@code Salary24qExportService}) maps persisted payslips + employee tax
 * identities + the TDS challan register into {@link DeducteeRow}s /
 * {@link ChallanRow}s; this class only formats.
 *
 * <p><b>FORMAT UNCERTAINTY - read before filing use.</b> This is a
 * <em>WorkZenHR-shaped</em> export, <b>NOT a verified FVU/NSDL 24Q file</b>:
 * same honesty pattern as {@link Contractor26qExport} and
 * {@link StatutoryExportEcr}. No verified 24Q layout, header record,
 * validation rules or deductor block exist in this repository, so nothing
 * here may be uploaded to TRACES/NSDL as-is; a CA must transform + validate
 * it against the current FVU specification first (and then validate the
 * resulting file through the IT portal's CSI/FVU flow). The first line of
 * every file ({@link #NOTICE_LINE}) says exactly that.</p>
 *
 * <ul>
 *   <li><b>Delimiter:</b> a parameter; the default {@link #DEFAULT_DELIMITER}
 *       is {@code |} (same documented choice as the contractor 26Q export -
 *       comma CSV would collide with free-text names). A null/blank
 *       delimiter falls back to the default.</li>
 *   <li><b>Field order</b> is the best-evidenced 24Q deductee shape pinned
 *       by {@code Salary24qExportTest} goldens as <em>our documented
 *       shape</em>, not a claimed FVU convention.</li>
 * </ul>
 *
 * <p><b>File shape</b> (CRLF-terminated lines):</p>
 * <ol>
 *   <li>Notice line ({@link #NOTICE_LINE}) - never delimited, always
 *       first.</li>
 *   <li>Metadata line: {@code #META} + FY label + quarter + TAN +
 *       deductee count + challan count + total TDS deducted + total
 *       challan principal + total interest (whole rupees; totals are the
 *       sums of the rendered whole-rupee row values, so the header always
 *       reconciles to the lines below it). TAN is the deductor identity
 *       (upper-cased; blank when the statutory profile has none).</li>
 *   <li>One {@code D} line per deductee entry: employee name, PAN
 *       (upper-cased), period {@code YYYY-MM}, amount paid (= payslip
 *       gross), TDS deducted, rate as a percent with 2dp derived from
 *       TDS/amount paid ({@code 0} when gross is zero - the row is still
 *       emitted when TDS is non-zero).</li>
 *   <li>One {@code C} line per challan: BSR code, challan serial, deposit
 *       date ({@code YYYY-MM-DD}), amount (principal), interest.</li>
 * </ol>
 *
 * <p><b>Money</b> is whole rupees via {@link StatutoryExportSupport#wholeRupees}
 * (engine round semantics); null amounts render {@code 0}. Free text is
 * sanitised like ECR ({@link StatutoryExportSupport#ecrText}) - no quoting.
 * Lines sort stably (deductees: period, PAN, name; challans: date, serial,
 * BSR) so identical inputs produce byte-identical files.</p>
 *
 * <p><b>Empty quarter:</b> notice + metadata only (counts/totals zero) -
 * never the empty string, mirroring 26Q: the file still names its
 * FY/quarter.</p>
 */
public final class Salary24qExport {

    /** Default field delimiter - WorkZenHR's documented choice, see class javadoc. */
    public static final String DEFAULT_DELIMITER = "|";

    /** First line of every file: the unverified-format warning, never delimited. */
    public static final String NOTICE_LINE =
            "# WorkZenHR 24Q-shaped export - NOT a verified FVU/NSDL 24Q file; transform and validate before filing";

    private Salary24qExport() {
    }

    /**
     * One deductee (employee) salary-TDS entry for the quarter.
     * {@code amountPaid} is the payslip gross, {@code periodYear}/{@code
     * periodMonth} the payslip calendar period.
     */
    public record DeducteeRow(
            String employeeName,
            String pan,
            BigDecimal amountPaid,
            BigDecimal tds,
            Integer periodYear,
            Integer periodMonth) {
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
        return build(fyLabel, quarter, null, deductees, challans, DEFAULT_DELIMITER);
    }

    /** Builds with a TAN and the {@link #DEFAULT_DELIMITER}. */
    public static String build(String fyLabel, int quarter, String tan,
                               List<DeducteeRow> deductees, List<ChallanRow> challans) {
        return build(fyLabel, quarter, tan, deductees, challans, DEFAULT_DELIMITER);
    }

    /**
     * Builds the 24Q-shaped text. A null/blank delimiter falls back to
     * {@link #DEFAULT_DELIMITER}; null lists/entries are skipped; an empty
     * quarter yields notice + metadata lines only.
     */
    public static String build(String fyLabel, int quarter, String tan,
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
                StatutoryExportSupport.ecrText(tanUpper(tan), delim),
                String.valueOf(totals.deducteeCount()),
                String.valueOf(totals.challanCount()),
                StatutoryExportSupport.wholeRupees(totals.totalTdsDeducted()),
                StatutoryExportSupport.wholeRupees(totals.totalChallanAmount()),
                StatutoryExportSupport.wholeRupees(totals.totalInterest())))).append("\r\n");

        for (DeducteeRow row : deducteeRows) {
            out.append(String.join(delim, List.of(
                    "D",
                    StatutoryExportSupport.ecrText(row.employeeName(), delim),
                    StatutoryExportSupport.ecrText(panUpper(row.pan()), delim),
                    periodText(row),
                    StatutoryExportSupport.wholeRupees(row.amountPaid()),
                    StatutoryExportSupport.wholeRupees(row.tds()),
                    ratePercent2dp(row.tds(), row.amountPaid())))).append("\r\n");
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

    /**
     * Derived withholding rate as a percent with 2dp: {@code tds / amountPaid
     * * 100}. Zero/absent gross renders {@code 0} (the row is only emitted
     * when gross or TDS is non-zero; see the service).
     */
    private static String ratePercent2dp(BigDecimal tds, BigDecimal amountPaid) {
        BigDecimal gross = PayrollEngineShared.orZero(amountPaid);
        if (gross.signum() == 0) {
            return "0";
        }
        return PayrollEngineShared.orZero(tds)
                .multiply(BigDecimal.valueOf(100))
                .divide(gross, 2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    private static String panUpper(String pan) {
        return pan == null ? "" : pan.trim().toUpperCase(Locale.ROOT);
    }

    private static String tanUpper(String tan) {
        return tan == null ? "" : tan.trim().toUpperCase(Locale.ROOT);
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
                .thenComparing(r -> StatutoryExportSupport.trimToEmpty(r.employeeName()),
                        String.CASE_INSENSITIVE_ORDER));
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
