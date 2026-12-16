package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Payroll GL journal surface (slice R3, Zoho Y13 parity; timing +
 * clearing config added by slice T10).
 *
 * <p>Generation requires the run to be {@code PAID} or {@code LOCKED} and is
 * idempotent per run: any existing journal for the run is deleted (lines
 * first) inside the same transaction before the fresh POSTED journal is
 * written, so re-generation after a GL-mapping fix replaces the posting
 * wholesale — the same delete-then-rebuild shape as run recalculation.
 * Since slice U2 that deletion covers the reversal too (reversal first:
 * its composite FK references the original), so a regenerated run never
 * keeps a stale reversal of a superseded original.
 *
 * <p><b>Timing (T10):</b> the 5-arg overload takes an explicit
 * {@link JournalTiming} — CASH dates the journal at the run's
 * {@code paidAt} (fallback generation date), ACCRUAL at the last day of
 * the run period month. A {@code null} timing resolves from the tenant
 * GL config ({@code accrualDefault}); the legacy 4-arg overload always
 * posts CASH, which keeps the mark-paid hook (and every pre-T10 caller)
 * byte-identical.
 *
 * <p>The {@code markPaid} hook is deliberately <b>not</b> wired here: the
 * facade-owned integrator inserts one call (documented on
 * {@link PayrollJournalServiceImpl}) so the journal posts in the mark-paid
 * transaction once both slices land together.
 */
public interface PayrollJournalService {

    /**
     * Generates (or regenerates) the journal for a PAID/LOCKED run on
     * CASH basis — the legacy overload (mark-paid hook included).
     *
     * @param employeeLevel true for per-employee lines, false (v1 default)
     *                      for run-level total lines
     */
    PayrollJournalResponse generateJournalForRun(String tenantId, String actorEmail, String runId,
                                                 boolean employeeLevel);

    /**
     * Generates (or regenerates) the journal with an explicit posting
     * basis. {@code timing == null} means "no explicit timing": the
     * tenant GL config default applies (ACCRUAL when its
     * {@code accrualDefault} is set, else CASH).
     *
     * @param employeeLevel true for per-employee lines, false for
     *                      run-level total lines
     * @param timing        CASH | ACCRUAL, or null for the config default
     */
    PayrollJournalResponse generateJournalForRun(String tenantId, String actorEmail, String runId,
                                                 boolean employeeLevel, JournalTiming timing);

    /**
     * Builds the Zoho-Books-shaped JSON payload for one POSTED journal
     * (original or reversal) and records a PREPARED sync-attempt row unless
     * an identical payload (same journal + hash) was prepared before.
     * Nothing is pushed anywhere: the payload is imported into Books by an
     * accountant. Requires {@code payroll:process} at the controller.
     */
    PayrollJournalSyncPayloadResponse buildSyncPayload(String tenantId, String actorEmail, String journalId);

    /**
     * The run's current ORIGINAL journal with lines in posting order
     * (404 if none). Slice V2: the additive {@code reversal} summary is
     * populated whenever a reversal exists (pass {@code false} via the
     * 3-arg overload for the exact pre-V2 payload shape).
     */
    PayrollJournalResponse getJournalForRun(String tenantId, String runId);

    /**
     * As {@link #getJournalForRun(String, String)}; {@code includeReversal}
     * controls the nested V2 {@code reversal} summary only — the top-level
     * journal is always the original, reversal lines are never merged in.
     * When {@code false} the reversal is not even looked up.
     */
    PayrollJournalResponse getJournalForRun(String tenantId, String runId, boolean includeReversal);

    /**
     * Slice V2: the run's reversal journal (with its mirrored lines) when
     * the accrual original has been reversed, else empty. Powers the
     * per-run CSV export's {@code ?includeReversal=true} line append;
     * 404 when the run or its original journal does not exist.
     */
    Optional<PayrollJournalResponse> getReversalJournalForRun(String tenantId, String runId);

    /**
     * Slice V2 date-range export source: flattened journal LINES of every
     * journal dated within {@code [from, to]} (both ends inclusive),
     * tenant-scoped, ordered by journal date then creation (lines in
     * posting order within a journal). {@code timing == null} means no
     * basis filter (legacy unstamped journals read CASH). Reversal
     * journals are included only when {@code includeReversals} — their
     * lines mirror the originals, so summing both double-counts (rows
     * carry {@code isReversal} to filter on). Validation (all 400):
     * both dates required, {@code from <= to}, and the span
     * {@code to - from} must not exceed 366 days.
     */
    List<PayrollJournalExportRow> listJournalsBetween(String tenantId, LocalDate from, LocalDate to,
                                                      JournalTiming timing, boolean includeReversals);

    /**
     * Slice U2: reverses the run's ACCRUAL journal. Creates a reversal
     * journal whose lines are the exact mirror of the original (debit and
     * credit swapped per line, same accounts/components/employee
     * granularity, totals equal to the original's), dated the day after
     * the accrual journal date (accrual journals are dated at period-end,
     * so the reversal lands on the first day of the next month). A CASH
     * journal, a missing journal date, or an already-reversed accrual is
     * a 409 (a second reversal attempt never returns the existing
     * reversal); no journal at all is a 404. Regenerating the original
     * afterwards deletes the reversal too, in the same transaction.
     */
    PayrollJournalResponse reverseAccrualJournalForRun(String tenantId, String actorEmail,
                                                       String runId);

    /**
     * The tenant's effective GL configuration (T10): the stored
     * {@code payroll_gl_config} row, or the builder defaults when no row
     * exists yet ({@code SALARY_PAYABLE_NET} / "Salary payable (net)" /
     * accrualDefault=false).
     */
    PayrollGlConfigResponse getGlConfig(String tenantId);

    /**
     * Upserts the tenant's GL configuration (T10): clearing account
     * code/name override + accrual-default flag. Blank code is a 400.
     */
    PayrollGlConfigResponse upsertGlConfig(String tenantId, String clearingAccountCode,
                                           String clearingAccountName, Boolean accrualDefault);
}
