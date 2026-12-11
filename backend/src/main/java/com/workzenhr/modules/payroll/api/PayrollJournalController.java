package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.JournalTiming;
import com.workzenhr.modules.payroll.application.PayrollJournalExportRow;
import com.workzenhr.modules.payroll.application.PayrollJournalLineResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalResponse;
import com.workzenhr.modules.payroll.application.PayrollJournalService;
import com.workzenhr.modules.payroll.application.PayrollJournalSyncPayloadResponse;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payroll GL journal endpoints (slice R3): generate/regenerate the journal
 * of a paid run, read it back, and export it as CSV for the books import.
 *
 * <p>Permission gates follow the run lifecycle: reads and the CSV exports
 * need {@code payroll:read_all}; generation needs {@code payroll:process} —
 * the same gate as {@code mark-paid}, because generation is the posting
 * step of the paid lifecycle (the facade's mark-paid hook will invoke it
 * under that same actor) and maker-checker already happened at run approval.
 * Tenant and actor always come from the session.
 *
 * <p><b>Timing (T10):</b> {@code ?timing=CASH|ACCRUAL} (case-insensitive)
 * selects the posting basis. Absent/blank means "no explicit timing" —
 * the service resolves the tenant GL config default. An unknown value is
 * parsed explicitly here and answered with a stable 400
 * ({@code VALIDATION_FAILED}) instead of relying on enum-binding errors.
 *
 * <p><b>Accrual reversal (U2):</b> {@code POST /runs/{runId}/journal/reverse-accrual}
 * posts the mirror reversal of the run's ACCRUAL journal (CASH journals
 * and double reversals are 409s from the service). Manual endpoint only —
 * nothing in the run lifecycle posts a reversal automatically.
 *
 * <p><b>Reversal-aware read + exports (V2):</b> {@code GET /runs/{runId}/journal}
 * still returns the ORIGINAL journal as the top-level response (contract
 * frozen); it additionally carries an additive nested {@code reversal}
 * object (id, journalDate, narration, totalDebit, totalCredit) when the
 * accrual original has been reversed. {@code ?includeReversal} defaults to
 * {@code true} (the field is additive, so legacy consumers are unaffected);
 * {@code ?includeReversal=false} reproduces the exact pre-V2 shape
 * ({@code reversal} null, not even looked up). The per-run CSV export
 * ({@code GET /runs/{runId}/journal/export?includeReversal=false}) appends
 * the reversal's lines after the original's only when asked, and always
 * carries the additive trailing {@code isReversal} column. The tenant-wide
 * date-range export ({@code GET /journals/export?from=&to=&timing=&includeReversals=})
 * flattens every journal in the inclusive date range; reversal lines
 * <b>mirror</b> their originals, so summing original + reversal rows
 * double-counts — filter on the {@code isReversal} column (or leave
 * {@code includeReversals=false}) before totalling a books import. Range
 * validation (400): both dates required as {@code YYYY-MM-DD},
 * {@code from <= to}, span at most 366 days.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll")
public class PayrollJournalController {

    private static final String READ = "payroll:read_all";
    private static final String PROCESS = "payroll:process";

    private final PayrollJournalService journalService;
    private final CurrentUserProvider currentUserProvider;

    public PayrollJournalController(PayrollJournalService journalService,
                                    CurrentUserProvider currentUserProvider) {
        this.journalService = journalService;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * POST /runs/{runId}/journal — generate (or idempotently regenerate) the
     * POSTED journal. The run must be PAID or LOCKED (409 otherwise).
     * {@code employeeLevel=true} writes per-employee lines instead of
     * run-level totals. {@code timing=ACCRUAL} dates the journal at the
     * period-month end, {@code timing=CASH} at paidAt; absent timing uses
     * the tenant GL config default (else CASH); unknown values are a 400.
     */
    @PostMapping("/runs/{runId}/journal")
    public ApiResponse<PayrollJournalResponse> generateJournal(
            @PathVariable String runId,
            @RequestParam(required = false, defaultValue = "false") boolean employeeLevel,
            @RequestParam(required = false) String timing) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(journalService.generateJournalForRun(
                actor.tenantId(), actor.email(), runId, employeeLevel, parseTiming(timing)));
    }

    /**
     * Explicit timing parse: blank/absent = null (service resolves the
     * tenant default / applies no filter); unknown values throw a stable
     * 400 here rather than depending on Spring's enum type-mismatch rendering.
     */
    static JournalTiming parseTiming(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return JournalTiming.parse(raw);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Invalid timing '" + raw + "'; use CASH or ACCRUAL.");
        }
    }

    /**
     * POST /runs/{runId}/journal/reverse-accrual — mirror-reverses the run's
     * ACCRUAL journal into the next month (original date + 1 day). 409 when
     * the journal is CASH-basis or has already been reversed; 404 when the
     * run has no journal. Same {@code payroll:process} gate as generation.
     */
    @PostMapping("/runs/{runId}/journal/reverse-accrual")
    public ApiResponse<PayrollJournalResponse> reverseAccrualJournal(@PathVariable String runId) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(journalService.reverseAccrualJournalForRun(
                actor.tenantId(), actor.email(), runId));
    }

    /**
     * GET /runs/{runId}/journal — the run's current ORIGINAL journal (404 when
     * none posted yet; U2), plus the V2 additive nested {@code reversal}
     * summary when the accrual original has been reversed.
     * {@code ?includeReversal} defaults to {@code true}; {@code false}
     * reproduces the pre-V2 payload ({@code reversal} null).
     */
    @GetMapping("/runs/{runId}/journal")
    public ApiResponse<PayrollJournalResponse> getJournal(
            @PathVariable String runId,
            @RequestParam(required = false, defaultValue = "true") boolean includeReversal) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(journalService.getJournalForRun(
                actor.tenantId(), runId, includeReversal));
    }

    /** Legacy direct-call overload (unmapped; the mapped form defaults includeReversal=true). */
    public ApiResponse<PayrollJournalResponse> getJournal(String runId) {
        return getJournal(runId, true);
    }

    /**
     * GET /runs/{runId}/journal/export — journal CSV (date, account, debit,
     * credit, component, employee, isReversal) for the accounting import, via
     * the module's {@link PayrollCsv} writer. 404 when no journal has been
     * generated. {@code ?includeReversal=true} appends the reversal's lines
     * after the original's (its own journalDate; {@code isReversal=true}) —
     * reversal lines mirror the originals, so totalling both double-counts.
     * The trailing {@code isReversal} column is additive (always present).
     */
    @GetMapping("/runs/{runId}/journal/export")
    public ResponseEntity<Object> exportJournal(
            @PathVariable String runId,
            @RequestParam(required = false, defaultValue = "false") boolean includeReversal) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        PayrollJournalResponse journal = journalService.getJournalForRun(
                actor.tenantId(), runId, false);
        List<List<Object>> rows = new ArrayList<>();
        appendExportLines(rows, journal);
        if (includeReversal) {
            journalService.getReversalJournalForRun(actor.tenantId(), runId)
                    .ifPresent(reversal -> appendExportLines(rows, reversal));
        }
        String csv = PayrollCsv.toCsv(
                List.of("journalDate", "accountCode", "accountName", "debit", "credit",
                        "componentKey", "employeeId", "isReversal"),
                rows);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"payroll-journal-" + sanitizeFilePart(runId) + ".csv\"")
                .body(csv);
    }

    /** Legacy direct-call overload (unmapped; the mapped form defaults includeReversal=false). */
    public ResponseEntity<Object> exportJournal(String runId) {
        return exportJournal(runId, false);
    }

    private static void appendExportLines(List<List<Object>> rows, PayrollJournalResponse journal) {
        for (PayrollJournalLineResponse line : journal.lines()) {
            List<Object> row = new ArrayList<>(8);
            row.add(journal.journalDate());
            row.add(line.accountCode());
            row.add(line.accountName());
            row.add(line.debit());
            row.add(line.credit());
            row.add(line.componentKey());
            row.add(line.employeeId());
            row.add(journal.isReversal());
            rows.add(row);
        }
    }

    /**
     * POST /journals/{journalId}/sync-payload - builds the Zoho-Books-shaped
     * JSON for one POSTED journal (original or reversal) and records a
     * PREPARED sync attempt unless the identical payload was prepared
     * before ({@code alreadySynced=true}). Nothing is pushed anywhere: an
     * accountant imports the returned payload into Books. Gate:
     * {@code payroll:process} (it writes the attempt row).
     */
    @PostMapping("/journals/{journalId}/sync-payload")
    public ApiResponse<PayrollJournalSyncPayloadResponse> buildSyncPayload(@PathVariable String journalId) {
        CurrentUser actor = currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(journalService.buildSyncPayload(
                actor.tenantId(), actor.email(), journalId));
    }

    /**
     * GET /journals/export — tenant-wide journal CSV for a date range, via
     * {@link PayrollCsv}: journalDate, runPeriod (YYYY-MM of the source run),
     * narration, accountCode, accountName, debit, credit, componentKey,
     * employeeId, timing, isReversal — one row per journal line, journals
     * ordered by date then creation. {@code from}/{@code to} are required
     * {@code YYYY-MM-DD} dates (both ends inclusive; {@code from <= to}; span
     * at most 366 days — all 400s). {@code timing} blank = both bases.
     * {@code includeReversals=false} (default) exports originals only;
     * {@code true} also exports reversal lines, which mirror their
     * originals — filter on {@code isReversal} before totalling.
     */
    @GetMapping("/journals/export")
    public ResponseEntity<Object> exportJournals(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String timing,
            @RequestParam(required = false, defaultValue = "false") boolean includeReversals) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        LocalDate fromDate = parseExportDate(from, "from");
        LocalDate toDate = parseExportDate(to, "to");
        JournalTiming timingFilter = parseTiming(timing);
        List<PayrollJournalExportRow> exportRows = journalService.listJournalsBetween(
                actor.tenantId(), fromDate, toDate, timingFilter, includeReversals);
        List<List<Object>> rows = new ArrayList<>(exportRows.size());
        for (PayrollJournalExportRow exportRow : exportRows) {
            List<Object> row = new ArrayList<>(11);
            row.add(exportRow.journalDate());
            row.add(exportRow.runPeriod());
            row.add(exportRow.narration());
            row.add(exportRow.accountCode());
            row.add(exportRow.accountName());
            row.add(exportRow.debit());
            row.add(exportRow.credit());
            row.add(exportRow.componentKey());
            row.add(exportRow.employeeId());
            row.add(exportRow.timing());
            row.add(exportRow.isReversal());
            rows.add(row);
        }
        String csv = PayrollCsv.toCsv(
                List.of("journalDate", "runPeriod", "narration", "accountCode", "accountName",
                        "debit", "credit", "componentKey", "employeeId", "timing", "isReversal"),
                rows);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"payroll-journals-" + fromDate + "-to-" + toDate + ".csv\"")
                .body(csv);
    }

    /**
     * Strict {@code YYYY-MM-DD} parse for the range export: missing/blank and
     * unparseable values are stable 400s here (before the service is touched),
     * never Spring binding errors. Range order/cap validation lives in the
     * service, which answers the same stable 400.
     */
    static LocalDate parseExportDate(String raw, String param) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Missing required export parameter '" + param + "'; use YYYY-MM-DD.");
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Invalid '" + param + "' date '" + raw + "'; use YYYY-MM-DD.");
        }
    }

    private static String sanitizeFilePart(String value) {
        if (value == null || value.isBlank()) {
            return "run";
        }
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
