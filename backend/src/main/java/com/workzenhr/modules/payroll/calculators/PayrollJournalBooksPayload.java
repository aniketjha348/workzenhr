package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/**
 * Pure builder for the WorkZenHR Books-import sync payload of one posted
 * payroll journal (slice W1). No repository, entity or HTTP concerns live
 * here — the service layer maps {@code PayrollJournal} /
 * {@code PayrollJournalLine} rows into {@link JournalInput} /
 * {@link LineInput} and the source run's period into {@code runPeriod}.
 *
 * <h3>Honesty label — read before integrating</h3>
 * <p>The JSON shape below is a <b>WorkZenHR Books-import shape</b>: it is
 * modelled on the field names the task specified for the hand-off
 * ({@code journal_id}, {@code journal_date}, {@code reference_number},
 * {@code narration}, {@code account_transactions[].account_id/debit/
 * credit/description}, {@code is_inclusive_of_tax}) and on this
 * repository's own journal vocabulary. It has <b>not been verified
 * against a live Zoho Books API</b> (no Books credentials/spec exist in
 * this repository — the R3/T10/U2/V2 journal slices deliberately stopped
 * at CSV export for the same reason), and nothing anywhere in this slice
 * calls Books over HTTP: the built payload is handed to the accountant /
 * Books import, and a live API push is deferred pending credentials.
 * Fields the live API might require differently (numeric account ids,
 * currency, organisation id…) are deliberately absent; in particular
 * {@code account_id} carries the WorkZenHR {@code accountCode} verbatim
 * (e.g. {@code SALARY_EXPENSE}, or a tenant-mapped clearing code) —
 * resolving WorkZenHR codes to Books account ids is the accountant's
 * mapping step, deferred with the account-id mapping table.
 *
 * <h3>Payload shape (compact JSON, fixed key order)</h3>
 * <pre>{@code
 * {"journal_id":"…","journal_date":"2026-10-31","reference_number":"WZ-<short>",
 *  "narration":"…","payroll_run_id":"…","run_period":"2026-10",
 *  "account_transactions":[
 *    {"account_id":"SALARY_EXPENSE","debit":50000.00,"credit":0.00,
 *     "description":"BASIC"},
 *    {"account_id":"SALARY_PAYABLE_NET","debit":0.00,"credit":57800.00,
 *     "description":"Salary payable (net)"}],
 *  "total_debit":76075.00,"total_credit":76075.00,"is_inclusive_of_tax":false}
 * }</pre>
 * Rules:
 * <ul>
 *   <li>{@code journal_date} is ISO {@code YYYY-MM-DD}.</li>
 *   <li>{@code reference_number} is {@code "WZ-"} plus the first 8
 *       alphanumeric characters of the journal id (hyphens/etc. stripped;
 *       shorter ids contribute all of themselves).</li>
 *   <li>{@code narration}, {@code payroll_run_id} and {@code run_period}
 *       render as {@code ""} when absent (a journal whose source run is
 *       gone still syncs, with an empty period).</li>
 *   <li>Money is a JSON number with exactly two decimals, plain
 *       (scale-2, {@code HALF_UP}, {@link BigDecimal#toPlainString})</li>
 *   <li>One {@code account_transactions} entry per journal line, in a
 *       deterministic order independent of input list order: by
 *       {@code sortOrder}, then account code, component key, employee id,
 *       debit and credit. {@code account_id} is the line's account code;
 *       {@code description} is {@code componentKey/employeeId} when both
 *       are present, just the non-blank one when only one is, else the
 *       account name, else the account code (the net-clearing line has
 *       neither component nor employee at run level and falls back to
 *       its account name).</li>
 *   <li>{@code is_inclusive_of_tax} is always {@code false}: journal
 *       amounts are tax-exclusive payroll postings in this system.</li>
 * </ul>
 *
 * <h3>Balance guard</h3>
 * <p>Line debits must equal line credits; when the journal header totals
 * are supplied they must equal the line sums as well; every line must be
 * one-sided and non-negative (the V21 line CHECK, re-asserted here
 * because a payload is handed outside this system) and the journal must
 * have a non-blank id, a journal date and at least one line. Any
 * violation throws {@link IllegalStateException} and produces no payload
 * — an unbalanced journal can never be handed off through this builder.
 *
 * <h3>Summary JSON</h3>
 * <p>{@link #summaryJson} produces the metadata stored on the sync
 * attempt row: journal/run ids, run period, journal date, reference
 * number, narration, timing, reversal link, line count and totals —
 * <b>never the lines themselves</b> (they are reproducible from
 * {@code payroll_journal_line}; the payload hash pins the hand-off).
 */
public final class PayrollJournalBooksPayload {

    private static final BigDecimal ZERO2 = BigDecimal.ZERO.setScale(2);

    private PayrollJournalBooksPayload() {
    }

    /**
     * Journal header facts for the payload. {@code runPeriod} is the
     * source run's {@code YYYY-MM} (null/blank renders {@code ""});
     * {@code timing} / {@code reversesJournalId} appear only in the
     * summary, never in the payload; header totals are nullable but when
     * either is given both must match the line sums (see class javadoc).
     */
    public record JournalInput(String journalId, String payrollRunId, LocalDate journalDate,
                               String narration, String runPeriod, String timing,
                               String reversesJournalId, BigDecimal totalDebit,
                               BigDecimal totalCredit) {
    }

    /** One journal line; {@code debit}/{@code credit} null reads {@code 0.00}. */
    public record LineInput(String accountCode, String accountName, BigDecimal debit,
                            BigDecimal credit, String componentKey, String employeeId,
                            Integer sortOrder) {
    }

    /** Balanced line totals (scale 2) shared by the payload and the summary. */
    private record Totals(List<LineInput> lines, BigDecimal totalDebit, BigDecimal totalCredit) {
    }

    /**
     * Builds the compact Books-import JSON for one journal.
     *
     * @throws IllegalStateException when the journal id/date is missing,
     *         there are no lines, a line is malformed (blank account,
     *         negative, both sides zero, both sides non-zero), the lines
     *         do not balance, or supplied header totals disagree with
     *         the line sums
     */
    public static String build(JournalInput journal, List<LineInput> lines) {
        Totals totals = validated(journal, lines);
        StringBuilder out = new StringBuilder(256);
        out.append('{');
        stringField(out, "journal_id", journal.journalId(), true);
        stringField(out, "journal_date", journal.journalDate().toString(), false);
        stringField(out, "reference_number", referenceNumber(journal.journalId()), false);
        stringField(out, "narration", nullToEmpty(journal.narration()), false);
        stringField(out, "payroll_run_id", nullToEmpty(journal.payrollRunId()), false);
        stringField(out, "run_period", nullToEmpty(journal.runPeriod()), false);
        out.append(",\"account_transactions\":[");
        boolean first = true;
        for (LineInput line : totals.lines()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append('{');
            stringField(out, "account_id", line.accountCode().trim(), true);
            out.append(",\"debit\":").append(money(line.debit()));
            out.append(",\"credit\":").append(money(line.credit()));
            out.append(",\"description\":").append(jsonString(description(line)));
            out.append('}');
        }
        out.append(']');
        out.append(",\"total_debit\":").append(money(totals.totalDebit()));
        out.append(",\"total_credit\":").append(money(totals.totalCredit()));
        out.append(",\"is_inclusive_of_tax\":false");
        out.append('}');
        return out.toString();
    }

    /**
     * The sync-attempt summary (metadata + totals only, never lines) for
     * the same journal/lines {@link #build} validates — callers build the
     * payload first, so a summary is only ever written for a payload that
     * passed the balance guard. Same {@link IllegalStateException}
     * contract as {@link #build}.
     */
    public static String summaryJson(JournalInput journal, List<LineInput> lines) {
        Totals totals = validated(journal, lines);
        StringBuilder out = new StringBuilder(256);
        out.append('{');
        stringField(out, "journal_id", journal.journalId(), true);
        stringField(out, "payroll_run_id", nullToEmpty(journal.payrollRunId()), false);
        stringField(out, "run_period", nullToEmpty(journal.runPeriod()), false);
        stringField(out, "journal_date", journal.journalDate().toString(), false);
        stringField(out, "reference_number", referenceNumber(journal.journalId()), false);
        stringField(out, "narration", nullToEmpty(journal.narration()), false);
        stringField(out, "timing", nullToEmpty(journal.timing()), false);
        out.append(",\"is_reversal\":").append(journal.reversesJournalId() != null);
        out.append(",\"reverses_journal_id\":");
        out.append(journal.reversesJournalId() == null ? "null"
                : jsonString(journal.reversesJournalId()));
        out.append(",\"line_count\":").append(totals.lines().size());
        out.append(",\"total_debit\":").append(money(totals.totalDebit()));
        out.append(",\"total_credit\":").append(money(totals.totalCredit()));
        out.append('}');
        return out.toString();
    }

    /**
     * {@code "WZ-"} + the first 8 alphanumeric characters of the journal
     * id (all of them when the id has fewer; a blank id — rejected by
     * {@link #build} before this is reached — renders just {@code "WZ-"}).
     */
    public static String referenceNumber(String journalId) {
        if (journalId == null) {
            return "WZ-";
        }
        String compact = journalId.replaceAll("[^A-Za-z0-9]", "");
        String shortId = compact.length() > 8 ? compact.substring(0, 8) : compact;
        return "WZ-" + shortId;
    }

    /** Lowercase hex SHA-256 (64 chars) of the payload's UTF-8 bytes. */
    public static String sha256Hex(String payload) {
        if (payload == null) {
            throw new IllegalArgumentException("payload is required for hashing.");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            // SHA-256 is a required algorithm on every Java runtime.
            throw new IllegalStateException("SHA-256 is not available.", ex);
        }
    }

    // ------------------------------------------------------------------
    // Validation / normalisation
    // ------------------------------------------------------------------

    private static Totals validated(JournalInput journal, List<LineInput> lines) {
        if (journal == null) {
            throw new IllegalStateException("Payroll journal sync payload: journal is required.");
        }
        if (isBlank(journal.journalId())) {
            throw new IllegalStateException(
                    "Payroll journal sync payload: journal id is required (journal "
                            + journal.journalId() + ").");
        }
        if (journal.journalDate() == null) {
            throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                    + journal.journalId() + " has no journal date.");
        }
        if (lines == null || lines.isEmpty()) {
            throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                    + journal.journalId() + " has no lines to sync.");
        }
        List<LineInput> normalized = new ArrayList<>(lines.size());
        BigDecimal totalDebit = ZERO2;
        BigDecimal totalCredit = ZERO2;
        for (LineInput line : lines) {
            if (line == null) {
                throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                        + journal.journalId() + " contains a null line.");
            }
            if (isBlank(line.accountCode())) {
                throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                        + journal.journalId() + " has a line with a blank account code.");
            }
            BigDecimal debit = scale2(line.debit());
            BigDecimal credit = scale2(line.credit());
            if (debit.signum() < 0 || credit.signum() < 0) {
                throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                        + journal.journalId() + " line " + line.accountCode()
                        + " is negative (debit=" + debit + ", credit=" + credit + ").");
            }
            if (debit.signum() == 0 && credit.signum() == 0) {
                throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                        + journal.journalId() + " line " + line.accountCode()
                        + " has zero debit and credit.");
            }
            if (debit.signum() != 0 && credit.signum() != 0) {
                throw new IllegalStateException("Payroll journal sync payload unbalanced: journal "
                        + journal.journalId() + " line " + line.accountCode()
                        + " has both debit " + debit + " and credit " + credit + ".");
            }
            normalized.add(new LineInput(line.accountCode(), line.accountName(), debit, credit,
                    line.componentKey(), line.employeeId(), line.sortOrder()));
            totalDebit = totalDebit.add(debit);
            totalCredit = totalCredit.add(credit);
        }
        totalDebit = scale2(totalDebit);
        totalCredit = scale2(totalCredit);
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new IllegalStateException("Payroll journal sync payload unbalanced: debits="
                    + totalDebit + ", credits=" + totalCredit + " for journal "
                    + journal.journalId() + ". Refusing to produce an unbalanced payload.");
        }
        if (journal.totalDebit() != null || journal.totalCredit() != null) {
            BigDecimal headerDebit = journal.totalDebit() == null ? null
                    : scale2(journal.totalDebit());
            BigDecimal headerCredit = journal.totalCredit() == null ? null
                    : scale2(journal.totalCredit());
            if (headerDebit == null || headerCredit == null
                    || headerDebit.compareTo(totalDebit) != 0
                    || headerCredit.compareTo(totalCredit) != 0) {
                throw new IllegalStateException("Payroll journal sync payload unbalanced: header "
                        + "totals (debit=" + headerDebit + ", credit=" + headerCredit
                        + ") do not match line sums (debit=" + totalDebit + ", credit="
                        + totalCredit + ") for journal " + journal.journalId()
                        + ". Refusing to produce an unbalanced payload.");
            }
        }
        normalized.sort(LINE_ORDER);
        return new Totals(List.copyOf(normalized), totalDebit, totalCredit);
    }

    /** Deterministic posting order: sortOrder, then account/component/employee/amounts. */
    private static final Comparator<LineInput> LINE_ORDER = Comparator
            .comparingInt((LineInput line) -> line.sortOrder() == null ? 0 : line.sortOrder())
            .thenComparing(line -> line.accountCode().trim())
            .thenComparing(LineInput::componentKey, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(LineInput::employeeId, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(LineInput::debit)
            .thenComparing(LineInput::credit);

    /** {@code componentKey/employeeId} when present, else account name, else account code. */
    private static String description(LineInput line) {
        String component = trimToNull(line.componentKey());
        String employee = trimToNull(line.employeeId());
        if (component != null) {
            return employee != null ? component + "/" + employee : component;
        }
        if (employee != null) {
            return employee;
        }
        String name = trimToNull(line.accountName());
        return name != null ? name : line.accountCode().trim();
    }

    // ------------------------------------------------------------------
    // JSON writing (hand-rolled: fixed key order + 2dp money are the
    // contract, and the hash pins the exact bytes produced)
    // ------------------------------------------------------------------

    private static void stringField(StringBuilder out, String name, String value, boolean first) {
        if (!first) {
            out.append(',');
        }
        out.append(jsonString(name)).append(':').append(jsonString(value));
    }

    /** JSON string literal: quotes/backslash/control chars escaped, other unicode passed through. */
    private static String jsonString(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }

    /** Money: scale-2 plain string (never scientific notation). */
    private static String money(BigDecimal value) {
        return scale2(value).toPlainString();
    }

    private static BigDecimal scale2(BigDecimal value) {
        return value == null ? ZERO2 : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
