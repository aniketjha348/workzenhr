package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.payroll.calculators.PayrollJournalBooksPayload;
import com.workzenhr.modules.payroll.calculators.PayrollJournalBuilder;
import com.workzenhr.modules.payroll.domain.PayrollGlConfig;
import com.workzenhr.modules.payroll.domain.PayrollJournal;
import com.workzenhr.modules.payroll.domain.PayrollJournalLine;
import com.workzenhr.modules.payroll.domain.PayrollJournalSyncAttempt;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.PayrollGlConfigRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollJournalSyncAttemptRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link PayrollJournalService} — payroll GL journal
 * generation from a paid run's payslips (slice R3).
 *
 * <p>Mapping assembly: live salary components contribute their GL accounts
 * ({@code glExpenseAccount} / {@code glLiabilityAccount}, null = builder
 * default; soft-deleted components fall back to defaults). Each payslip's
 * {@code calculationSnapshot} JSON (full-month component lines written at
 * compute time) is parsed here; a malformed snapshot fails generation
 * loudly (400) rather than silently bucket-mapping money. Balance is
 * enforced by {@link PayrollJournalBuilder}: an unbalanced build throws and
 * the transaction rolls back — a partial or unbalanced journal never
 * persists.
 *
 * <p>Idempotency: generation deletes the run's existing journal lines and
 * header inside the same transaction, then writes the fresh POSTED
 * journal — the recalc/arrears delete-then-regenerate precedent. Since
 * slice U2 (V31) a run may also carry ONE reversal of its accrual
 * original, so regeneration deletes the reversal first (its composite FK
 * {@code (tenant_id, reverses_journal_id)} references the original
 * header) and then the original; {@code getJournalForRun} always returns
 * the original ({@code reverses_journal_id IS NULL}) — since slice V2 it
 * additionally carries the additive nested {@code reversal} summary
 * (id/date/narration/totals) when a reversal exists and the caller asked
 * for it, and {@link #listJournalsBetween} flattens a date range of
 * journals (originals, reversals only when asked) into CSV export rows.
 *
 * <p><b>Provisions + accrual reversal (slice U2):</b> payslip
 * {@code gratuityProvision} / {@code statutoryBonus} flow into the builder
 * as non-cash Dr-expense/Cr-payable pairs that never touch net clearing.
 * {@link #reverseAccrualJournalForRun} mirrors an ACCRUAL original into a
 * reversal dated {@code journalDate + 1 day} (accrual journals date at
 * period-end, so the reversal posts on the next month's first day);
 * CASH originals and double reversals are 409s. The reversal is a manual
 * endpoint only — the mark-paid hook below is unchanged.
 *
 * <p><b>Timing + clearing (slice T10):</b> the 5-arg overload posts on the
 * requested basis — CASH dated at {@code paidAt} (fallback today), ACCRUAL
 * dated the last day of the run period month; the narration carries the
 * basis suffix (" — Cash basis" / " — Accrual basis") and the basis is
 * persisted on {@code payroll_journal.timing} (V29). A null timing
 * resolves from the tenant GL config ({@code accrual_default}); the
 * legacy 4-arg overload always posts CASH explicitly (mark-paid hook
 * unchanged). The tenant config row ({@code payroll_gl_config}) also
 * overrides the net-pay clearing account handed to the builder; with no
 * row the builder defaults apply.
 *
 * <p><b>markPaid hook (for the facade integrator, NOT wired in this slice):</b>
 * inside {@code PayrollRunServiceImpl.markPayrollRunPaid}, after
 * {@code run.setStatus(PAID); run.setPaidAt(...)} and the run save, call —
 * in the same transaction, so payment and posting commit or roll back
 * together:
 * <pre>{@code
 * journalService.generateJournalForRun(tenant, actorEmail, run.getId(), false);
 * }</pre>
 * Fail-soft vs fail-hard is the integrator's documented choice: fail-hard
 * (propagate) guarantees no paid run exists without its journal; the
 * manual endpoint below remains the repair path either way (PAID/LOCKED
 * runs may always regenerate, which is also how a mapping fix reposts).
 */
@Service
@Transactional(readOnly = true)
public class PayrollJournalServiceImpl implements PayrollJournalService {

    private static final String PAID = "PAID";
    private static final String LOCKED = "LOCKED";

    /**
     * Slice V2: maximum date-range export span — {@code DAYS.between(from, to)}
     * must not exceed this (a single-day range is 0; a full leap year
     * Jan 1 → Dec 31 is 365). Beyond it the export is a 400, not a silent
     * truncation, so a books import can never quietly drop journals.
     */
    static final long MAX_EXPORT_RANGE_DAYS = 366;

    private static final ObjectMapper SNAPSHOT_MAPPER = new ObjectMapper();

    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final SalaryComponentRepository componentRepository;
    private final PayrollJournalRepository journalRepository;
    private final PayrollJournalLineRepository journalLineRepository;
    /** T10 GL config; null only in the legacy test constructor (no-row defaults apply). */
    private final PayrollGlConfigRepository glConfigRepository;
    /** Books-sync attempt log (V34); null only in the legacy test constructor (no row recorded). */
    private final PayrollJournalSyncAttemptRepository syncAttemptRepository;

    @Autowired
    public PayrollJournalServiceImpl(PayrollRunRepository runRepository,
                                     PayslipRepository payslipRepository,
                                     SalaryComponentRepository componentRepository,
                                     PayrollJournalRepository journalRepository,
                                     PayrollJournalLineRepository journalLineRepository,
                                     PayrollGlConfigRepository glConfigRepository,
                                     PayrollJournalSyncAttemptRepository syncAttemptRepository) {
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.componentRepository = componentRepository;
        this.journalRepository = journalRepository;
        this.journalLineRepository = journalLineRepository;
        this.glConfigRepository = glConfigRepository;
        this.syncAttemptRepository = syncAttemptRepository;
    }

    /** Legacy constructor (pre-T10 tests): no GL config row — builder defaults + CASH resolution. */
    public PayrollJournalServiceImpl(PayrollRunRepository runRepository,
                                     PayslipRepository payslipRepository,
                                     SalaryComponentRepository componentRepository,
                                     PayrollJournalRepository journalRepository,
                                     PayrollJournalLineRepository journalLineRepository) {
        this(runRepository, payslipRepository, componentRepository, journalRepository,
                journalLineRepository, null, null);
    }

    /** Pre-V34 construction (T10 tests): GL config present, no sync-attempt log. */
    public PayrollJournalServiceImpl(PayrollRunRepository runRepository,
                                     PayslipRepository payslipRepository,
                                     SalaryComponentRepository componentRepository,
                                     PayrollJournalRepository journalRepository,
                                     PayrollJournalLineRepository journalLineRepository,
                                     PayrollGlConfigRepository glConfigRepository) {
        this(runRepository, payslipRepository, componentRepository, journalRepository,
                journalLineRepository, glConfigRepository, null);
    }

    @Override
    @Transactional
    public PayrollJournalResponse generateJournalForRun(String tenantId, String actorEmail,
                                                        String runId, boolean employeeLevel) {
        // Legacy overload (mark-paid hook included): always explicit CASH,
        // regardless of any tenant accrual default (T10).
        return generateJournal(tenantId, actorEmail, runId, employeeLevel, JournalTiming.CASH);
    }

    @Override
    @Transactional
    public PayrollJournalResponse generateJournalForRun(String tenantId, String actorEmail,
                                                        String runId, boolean employeeLevel,
                                                        JournalTiming timing) {
        // Null timing = no explicit basis requested: resolve from the
        // tenant GL config inside generateJournal (accrualDefault).
        return generateJournal(tenantId, actorEmail, runId, employeeLevel, timing);
    }

    private PayrollJournalResponse generateJournal(String tenantId, String actorEmail,
                                                   String runId, boolean employeeLevel,
                                                   JournalTiming requestedTiming) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findRun(tenant, runId);
        if (!PAID.equals(run.getStatus()) && !LOCKED.equals(run.getStatus())) {
            throw PayrollMapper.conflict("Only a paid or locked run can be journalised; "
                    + "run status is " + run.getStatus() + ".");
        }
        List<Payslip> payslips = payslipRepository.findByTenantIdAndPayrollRunId(tenant, runId);
        if (payslips == null || payslips.isEmpty()) {
            throw PayrollMapper.conflict("Run has no payslips to journal.");
        }

        Map<String, PayrollJournalBuilder.ComponentGlMapping> mapping = glMapping(tenant);
        List<PayrollJournalBuilder.PayslipInput> inputs = new ArrayList<>(payslips.size());
        for (Payslip payslip : payslips) {
            inputs.add(toInput(payslip));
        }

        // T10: one config lookup drives both the null-timing resolution
        // and the clearing-account override handed to the builder.
        PayrollGlConfig config = glConfig(tenant);
        JournalTiming timing = requestedTiming != null ? requestedTiming : defaultTiming(config);
        PayrollJournalBuilder.ClearingAccount clearing = clearingAccount(config);
        // Resolve (and validate) the posting date before any write, like the build below.
        LocalDate date = journalDate(run, timing);

        PayrollJournalBuilder.JournalDraft draft;
        try {
            draft = PayrollJournalBuilder.build(inputs, mapping, employeeLevel, clearing);
        } catch (IllegalStateException ex) {
            throw PayrollMapper.conflict("Payroll journal is unbalanced and was not posted: "
                    + ex.getMessage());
        }

        // Idempotent regeneration: delete the run's previous journal (lines
        // first for the composite FK), then write the fresh POSTED journal.
        // U2: the run's reversal (if any) goes first — its composite FK
        // (tenant_id, reverses_journal_id) references the original header,
        // so the original cannot be deleted while the reversal still
        // points at it. Bulk deletes execute immediately (the
        // payslip-recalc precedent) and each helper flushes, so the V31
        // partial uniques free up before the replacement header inserts.
        journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNotNull(
                tenant, runId).ifPresent(reversal -> deleteJournalWithLines(tenant, reversal));
        journalRepository.findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(
                tenant, runId).ifPresent(existing -> deleteJournalWithLines(tenant, existing));

        LocalDateTime now = LocalDateTime.now();
        PayrollJournal journal = new PayrollJournal();
        journal.setTenantId(tenant);
        journal.setPayrollRunId(run.getId());
        journal.setJournalDate(date);
        journal.setNarration(narration(run, timing));
        journal.setTiming(timing.name());
        journal.setReversesJournalId(null); // an original, never a reversal (U2/V31)
        journal.setTotalDebit(draft.totalDebit());
        journal.setTotalCredit(draft.totalCredit());
        journal.setCreatedBy(PayrollMapper.trimToNull(actorEmail));
        journal.setStatus(PayrollJournal.STATUS_POSTED);
        journal.setCreatedAt(now);
        PayrollJournal saved = journalRepository.save(journal);

        List<PayrollJournalLineResponse> lines = new ArrayList<>(draft.lines().size());
        for (PayrollJournalBuilder.DraftLine draftLine : draft.lines()) {
            PayrollJournalLine line = new PayrollJournalLine();
            line.setTenantId(tenant);
            line.setJournalId(saved.getId());
            line.setAccountCode(draftLine.accountCode());
            line.setAccountName(draftLine.accountName());
            line.setDebit(draftLine.debit());
            line.setCredit(draftLine.credit());
            line.setComponentKey(draftLine.componentKey());
            line.setEmployeeId(draftLine.employeeId());
            line.setSortOrder(draftLine.sortOrder());
            line.setCreatedAt(now);
            PayrollJournalLine savedLine = journalLineRepository.save(line);
            lines.add(toLineResponse(savedLine));
        }
        return toResponse(saved, lines);
    }

    @Override
    public PayrollJournalResponse getJournalForRun(String tenantId, String runId) {
        // V2: the 2-arg read now carries the nested reversal summary
        // whenever one exists (additive field; pre-V2 consumers unaffected).
        return getJournalForRun(tenantId, runId, true);
    }

    @Override
    public PayrollJournalResponse getJournalForRun(String tenantId, String runId,
                                                   boolean includeReversal) {
        String tenant = PayrollMapper.tenant(tenantId);
        findRun(tenant, runId);
        // U2/V2: always the ORIGINAL journal at top level — a run's accrual
        // reversal (when one exists) is exposed only as the nested V2
        // summary (and as the reverse-accrual response); its mirrored lines
        // are never merged into the original's.
        PayrollJournal journal = journalRepository
                .findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(tenant, runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll journal"));
        PayrollJournalReversalResponse reversal = null;
        if (includeReversal) {
            reversal = journalRepository.findByTenantIdAndReversesJournalId(tenant, journal.getId())
                    .map(PayrollJournalServiceImpl::toReversalResponse)
                    .orElse(null);
        }
        return toResponse(journal, linesOf(tenant, journal), reversal);
    }

    @Override
    public Optional<PayrollJournalResponse> getReversalJournalForRun(String tenantId, String runId) {        String tenant = PayrollMapper.tenant(tenantId);
        findRun(tenant, runId);
        PayrollJournal original = journalRepository
                .findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(tenant, runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll journal"));
        return journalRepository.findByTenantIdAndReversesJournalId(tenant, original.getId())
                .map(reversal -> toResponse(reversal, linesOf(tenant, reversal)));
    }

    @Override
    @Transactional
    public PayrollJournalSyncPayloadResponse buildSyncPayload(String tenantId, String actorEmail,
                                                              String journalId) {
        String tenant = PayrollMapper.tenant(tenantId);
        String id = PayrollMapper.trimToNull(journalId);
        if (id == null) {
            throw PayrollMapper.invalid("Journal id is required.");
        }
        PayrollJournal journal = journalRepository.findByTenantIdAndId(tenant, id)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll journal"));
        PayrollRun run = journal.getPayrollRunId() == null ? null
                : runRepository.findByTenantIdAndId(tenant, journal.getPayrollRunId()).orElse(null);
        String runPeriod = run == null || run.getPeriodYear() == null || run.getPeriodMonth() == null
                ? ""
                : String.format(Locale.ROOT, "%04d-%02d", run.getPeriodYear(), run.getPeriodMonth());
        List<PayrollJournalLine> rows = journalLineRepository
                .findByTenantIdAndJournalIdOrderBySortOrderAsc(tenant, id);
        List<PayrollJournalBooksPayload.LineInput> lines = new ArrayList<>();
        for (PayrollJournalLine row : rows) {
            lines.add(new PayrollJournalBooksPayload.LineInput(row.getAccountCode(), row.getAccountName(),
                    row.getDebit(), row.getCredit(), row.getComponentKey(), row.getEmployeeId(),
                    row.getSortOrder()));
        }
        PayrollJournalBooksPayload.JournalInput input = new PayrollJournalBooksPayload.JournalInput(
                journal.getId(), journal.getPayrollRunId(), journal.getJournalDate(), journal.getNarration(),
                runPeriod, journal.getTiming(), journal.getReversesJournalId(),
                journal.getTotalDebit(), journal.getTotalCredit());
        String payload;
        String summary;
        try {
            payload = PayrollJournalBooksPayload.build(input, lines);
            summary = PayrollJournalBooksPayload.summaryJson(input, lines);
        } catch (IllegalStateException ex) {
            // Unbalanced/malformed journal: never hand out a bad file.
            throw PayrollMapper.conflict("Journal cannot be synced: " + ex.getMessage());
        }
        String hash = PayrollJournalBooksPayload.sha256Hex(payload);
        if (syncAttemptRepository != null
                && syncAttemptRepository.findByTenantIdAndJournalIdAndPayloadHash(tenant, id, hash).isPresent()) {
            return new PayrollJournalSyncPayloadResponse(id, payload, hash, true);
        }
        if (syncAttemptRepository != null) {
            PayrollJournalSyncAttempt attempt = new PayrollJournalSyncAttempt();
            attempt.setTenantId(tenant);
            attempt.setJournalId(id);
            attempt.setSyncFormat("BOOKS_JSON");
            attempt.setStatus("PREPARED");
            attempt.setPayloadHash(hash);
            attempt.setPayloadSummaryJson(summary);
            attempt.setCreatedBy(PayrollMapper.trimToNull(actorEmail));
            attempt.setCreatedAt(LocalDateTime.now());
            syncAttemptRepository.save(attempt);
        }
        return new PayrollJournalSyncPayloadResponse(id, payload, hash, false);
    }

    @Override
    public List<PayrollJournalExportRow> listJournalsBetween(String tenantId, LocalDate from,
                                                             LocalDate to, JournalTiming timing,
                                                             boolean includeReversals) {
        String tenant = PayrollMapper.tenant(tenantId);
        if (from == null || to == null) {
            throw PayrollMapper.invalid("Journal export range requires both from and to dates.");
        }
        if (from.isAfter(to)) {
            throw PayrollMapper.invalid("Journal export range from (" + from
                    + ") must be on or before to (" + to + ").");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_EXPORT_RANGE_DAYS) {
            throw PayrollMapper.invalid("Journal export range exceeds the maximum of "
                    + MAX_EXPORT_RANGE_DAYS + " days; narrow the range.");
        }

        // BETWEEN is inclusive on both ends and the finders order by
        // journalDate, then createdAt. The range is capped above, so the
        // result set (days × runs per tenant) stays export-sized; the
        // optional timing filter is then applied here (legacy unstamped
        // journals normalise to CASH, matching toResponse).
        List<PayrollJournal> journals = includeReversals
                ? journalRepository
                        .findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
                                tenant, from, to)
                : journalRepository
                        .findByTenantIdAndJournalDateBetweenAndReversesJournalIdIsNullOrderByJournalDateAscCreatedAtAsc(
                                tenant, from, to);
        if (journals == null || journals.isEmpty()) {
            return List.of();
        }

        Map<String, PayrollRun> runsById = new LinkedHashMap<>();
        List<PayrollJournalExportRow> rows = new ArrayList<>();
        for (PayrollJournal journal : journals) {
            if (journal == null) {
                continue;
            }
            String journalTiming = normalizedTiming(journal);
            if (timing != null && !timing.name().equals(journalTiming)) {
                continue;
            }
            String runPeriod = runPeriod(journal, tenant, runsById);
            List<PayrollJournalLine> lines = journalLineRepository
                    .findByTenantIdAndJournalIdOrderBySortOrderAsc(tenant, journal.getId());
            if (lines == null) {
                continue;
            }
            for (PayrollJournalLine line : lines) {
                if (line == null) {
                    continue;
                }
                rows.add(new PayrollJournalExportRow(journal.getJournalDate(), runPeriod,
                        journal.getNarration(), line.getAccountCode(), line.getAccountName(),
                        line.getDebit(), line.getCredit(), line.getComponentKey(),
                        line.getEmployeeId(), journalTiming, journal.isReversal()));
            }
        }
        return List.copyOf(rows);
    }

    /** The journal's lines in posting order (empty when the repo returns null). */
    private List<PayrollJournalLineResponse> linesOf(String tenant, PayrollJournal journal) {
        List<PayrollJournalLine> rows = journalLineRepository
                .findByTenantIdAndJournalIdOrderBySortOrderAsc(tenant, journal.getId());
        return rows == null ? List.of()
                : rows.stream().map(PayrollJournalServiceImpl::toLineResponse).toList();
    }

    /** Source run's {@code YYYY-MM} for the export row; null when the run/period is gone. */
    private String runPeriod(PayrollJournal journal, String tenant, Map<String, PayrollRun> cache) {
        String runId = journal.getPayrollRunId();
        if (runId == null) {
            return null;
        }
        if (!cache.containsKey(runId)) {
            cache.put(runId, runRepository.findByTenantIdAndId(tenant, runId).orElse(null));
        }
        PayrollRun run = cache.get(runId);
        if (run == null || run.getPeriodMonth() == null || run.getPeriodYear() == null) {
            return null;
        }
        return String.format(Locale.ROOT, "%04d-%02d", run.getPeriodYear(), run.getPeriodMonth());
    }

    @Override
    @Transactional
    public PayrollJournalResponse reverseAccrualJournalForRun(String tenantId, String actorEmail,
                                                              String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = findRun(tenant, runId);
        PayrollJournal original = journalRepository
                .findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(tenant, runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll journal"));

        // Legacy rows / unstamped fixtures read CASH (the V29 DEFAULT), so
        // only a journal explicitly stamped ACCRUAL can ever be reversed.
        String timing = PayrollMapper.trimToNull(original.getTiming());
        timing = timing == null ? JournalTiming.CASH.name() : timing.toUpperCase(Locale.ROOT);
        if (!JournalTiming.ACCRUAL.name().equals(timing)) {
            throw PayrollMapper.conflict("Only an accrual journal can be reversed; "
                    + "journal " + original.getId() + " is " + timing + " basis.");
        }
        if (journalRepository.findByTenantIdAndReversesJournalId(tenant, original.getId())
                .isPresent()) {
            throw PayrollMapper.conflict("Accrual journal " + original.getId()
                    + " has already been reversed; a second reversal was not posted.");
        }
        if (original.getJournalDate() == null) {
            throw PayrollMapper.invalid("Cannot reverse accrual journal " + original.getId()
                    + ": its journal date is missing.");
        }

        List<PayrollJournalLine> originalLines = journalLineRepository
                .findByTenantIdAndJournalIdOrderBySortOrderAsc(tenant, original.getId());

        LocalDateTime now = LocalDateTime.now();
        PayrollJournal reversal = new PayrollJournal();
        reversal.setTenantId(tenant);
        reversal.setPayrollRunId(original.getPayrollRunId());
        // Accrual journals date at period-end, so +1 day is the first day
        // of the next month — the reversal posts in the following period.
        reversal.setJournalDate(original.getJournalDate().plusDays(1));
        reversal.setNarration(reversalNarration(original, run));
        // Mirror totals: the original's credits become the reversal's
        // debits and vice versa (equal on any persisted balanced journal).
        reversal.setTotalDebit(scale2(original.getTotalCredit()));
        reversal.setTotalCredit(scale2(original.getTotalDebit()));
        reversal.setCreatedBy(PayrollMapper.trimToNull(actorEmail));
        reversal.setStatus(PayrollJournal.STATUS_POSTED);
        reversal.setTiming(JournalTiming.ACCRUAL.name());
        reversal.setReversesJournalId(original.getId());
        reversal.setCreatedAt(now);
        PayrollJournal saved = journalRepository.save(reversal);

        List<PayrollJournalLineResponse> lines = new ArrayList<>();
        if (originalLines != null) {
            for (PayrollJournalLine originalLine : originalLines) {
                if (originalLine == null) {
                    continue;
                }
                PayrollJournalLine line = new PayrollJournalLine();
                line.setTenantId(tenant);
                line.setJournalId(saved.getId());
                line.setAccountCode(originalLine.getAccountCode());
                line.setAccountName(originalLine.getAccountName());
                // Exact mirror: debit <-> credit swapped, everything else kept.
                line.setDebit(scale2(originalLine.getCredit()));
                line.setCredit(scale2(originalLine.getDebit()));
                line.setComponentKey(originalLine.getComponentKey());
                line.setEmployeeId(originalLine.getEmployeeId());
                line.setSortOrder(originalLine.getSortOrder());
                line.setCreatedAt(now);
                lines.add(toLineResponse(journalLineRepository.save(line)));
            }
        }
        return toResponse(saved, lines);
    }

    /** Deletes one journal's lines (first, for the composite FK) then its header. */
    private void deleteJournalWithLines(String tenant, PayrollJournal journal) {
        List<PayrollJournalLine> lines = journalLineRepository
                .findByTenantIdAndJournalIdOrderBySortOrderAsc(tenant, journal.getId());
        journalLineRepository.deleteAllInBatch(lines == null ? List.of() : lines);
        // Bulk delete executes immediately (the payslip-recalc precedent);
        // the flush keeps the FK/unique ordering explicit for callers that
        // delete a reversal and its original back to back (U2 regeneration).
        journalRepository.deleteAllInBatch(List.of(journal));
        journalRepository.flush();
    }

    /** Original narration (or the regenerated accrual text) plus the reversal suffix. */
    private static String reversalNarration(PayrollJournal original, PayrollRun run) {
        String base = PayrollMapper.trimToNull(original.getNarration());
        if (base == null) {
            base = narration(run, JournalTiming.ACCRUAL);
        }
        String text = base + " — Reversal of " + original.getId();
        return text.length() > 255 ? text.substring(0, 255) : text;
    }

    private static BigDecimal scale2(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2)
                : value.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public PayrollGlConfigResponse getGlConfig(String tenantId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollGlConfig config = glConfig(tenant);
        if (config == null) {
            // Effective defaults (builder chart) so clients can prefill:
            // SALARY_PAYABLE_NET / "Salary payable (net)" / cash default.
            return new PayrollGlConfigResponse(PayrollJournalBuilder.SALARY_PAYABLE_NET,
                    "Salary payable (net)", false);
        }
        return toGlConfigResponse(config);
    }

    @Override
    @Transactional
    public PayrollGlConfigResponse upsertGlConfig(String tenantId, String clearingAccountCode,
                                                  String clearingAccountName, Boolean accrualDefault) {
        String tenant = PayrollMapper.tenant(tenantId);
        String code = PayrollMapper.trimToNull(clearingAccountCode);
        if (code == null) {
            throw PayrollMapper.invalid("Clearing account code is required.");
        }
        if (code.length() > 255) {
            throw PayrollMapper.invalid("Clearing account code must be at most 255 characters.");
        }
        String name = PayrollMapper.trimToNull(clearingAccountName);
        if (name != null && name.length() > 255) {
            throw PayrollMapper.invalid("Clearing account name must be at most 255 characters.");
        }
        if (glConfigRepository == null) {
            throw new IllegalStateException("Payroll GL config repository is not wired.");
        }
        PayrollGlConfig config = glConfigRepository.findByTenantId(tenant)
                .orElseGet(() -> new PayrollGlConfig(tenant));
        config.setClearingAccountCode(code);
        config.setClearingAccountName(name);
        config.setAccrualDefault(Boolean.TRUE.equals(accrualDefault));
        return toGlConfigResponse(glConfigRepository.save(config));
    }

    // ------------------------------------------------------------------
    // Assembly helpers
    // ------------------------------------------------------------------

    /** The tenant's GL config row, or null when unset / repo unwired (legacy tests). */
    private PayrollGlConfig glConfig(String tenant) {
        if (glConfigRepository == null) {
            return null;
        }
        return glConfigRepository.findByTenantId(tenant).orElse(null);
    }

    /** Null-timing resolution: config accrualDefault wins; no row = CASH. */
    private static JournalTiming defaultTiming(PayrollGlConfig config) {
        return config != null && Boolean.TRUE.equals(config.getAccrualDefault())
                ? JournalTiming.ACCRUAL : JournalTiming.CASH;
    }

    /** Builder clearing override from the config row; null = builder defaults. */
    private static PayrollJournalBuilder.ClearingAccount clearingAccount(PayrollGlConfig config) {
        if (config == null || PayrollMapper.trimToNull(config.getClearingAccountCode()) == null) {
            return null;
        }
        return new PayrollJournalBuilder.ClearingAccount(config.getClearingAccountCode(),
                config.getClearingAccountName());
    }

    private static PayrollGlConfigResponse toGlConfigResponse(PayrollGlConfig config) {
        return new PayrollGlConfigResponse(config.getClearingAccountCode(),
                config.getClearingAccountName(), Boolean.TRUE.equals(config.getAccrualDefault()));
    }

    private PayrollRun findRun(String tenant, String runId) {
        return runRepository.findByTenantIdAndId(tenant, runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll run"));
    }

    private Map<String, PayrollJournalBuilder.ComponentGlMapping> glMapping(String tenant) {
        List<SalaryComponent> components = componentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant);
        Map<String, PayrollJournalBuilder.ComponentGlMapping> mapping = new LinkedHashMap<>();
        if (components != null) {
            for (SalaryComponent component : components) {
                if (component == null || component.getKey() == null) {
                    continue;
                }
                mapping.putIfAbsent(component.getKey().trim().toUpperCase(java.util.Locale.ROOT),
                        new PayrollJournalBuilder.ComponentGlMapping(component.getKey(),
                                component.getName(), component.getGlExpenseAccount(),
                                component.getGlLiabilityAccount()));
            }
        }
        return mapping;
    }

    private PayrollJournalBuilder.PayslipInput toInput(Payslip payslip) {
        return new PayrollJournalBuilder.PayslipInput(
                payslip.getEmployeeId(),
                payslip.getWorkingDays(),
                payslip.getPaidDays(),
                payslip.getBasic(),
                payslip.getHra(),
                payslip.getAllowances(),
                payslip.getVariablePay(),
                payslip.getGross(),
                payslip.getPfEmployee(),
                payslip.getEsiEmployee(),
                payslip.getTds(),
                payslip.getProfessionalTax(),
                payslip.getLwf(),
                payslip.getLwfEmployer(),
                payslip.getOtherDeductions(),
                payslip.getTotalDeductions(),
                payslip.getNet(),
                payslip.getEmployerPf(),
                payslip.getEmployerEsi(),
                payslip.getEdli(),
                payslip.getEpsWages(),
                // U2: engine-computed non-cash provision buckets (null in
                // legacy fixtures reads zero in the builder).
                payslip.getGratuityProvision(),
                payslip.getStatutoryBonus(),
                parseSnapshot(payslip));
    }

    /**
     * Parses the immutable calculation snapshot (JSON array of
     * {@code {key, category, amount}} full-month lines). Null/blank = legacy
     * bucket mode; malformed JSON fails loudly (400).
     */
    private static List<PayrollJournalBuilder.SnapshotLine> parseSnapshot(Payslip payslip) {
        String json = payslip.getCalculationSnapshot();
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = SNAPSHOT_MAPPER.readTree(json);
            if (!root.isArray()) {
                throw PayrollMapper.invalid("Payslip calculation snapshot is malformed "
                        + "(employee " + payslip.getEmployeeId() + "); refusing to journal it.");
            }
            List<PayrollJournalBuilder.SnapshotLine> lines = new ArrayList<>(root.size());
            for (JsonNode node : root) {
                String key = node.path("key").asText(null);
                String category = node.path("category").asText(null);
                BigDecimal amount = node.hasNonNull("amount")
                        ? node.get("amount").decimalValue() : null;
                lines.add(new PayrollJournalBuilder.SnapshotLine(key, category, amount));
            }
            return List.copyOf(lines);
        } catch (com.workzenhr.common.BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw PayrollMapper.invalid("Payslip calculation snapshot is malformed "
                    + "(employee " + payslip.getEmployeeId() + "); refusing to journal it.");
        }
    }

    /**
     * Journal date by basis (T10): CASH = paidAt date (fallback today, the
     * pre-T10 rule); ACCRUAL = last day of the run period month. A missing
     * or invalid period on an accrual posting fails loudly (400) rather
     * than silently cash-dating it.
     */
    private static LocalDate journalDate(PayrollRun run, JournalTiming timing) {
        if (timing == JournalTiming.ACCRUAL) {
            Integer month = run.getPeriodMonth();
            Integer year = run.getPeriodYear();
            if (month == null || year == null) {
                throw PayrollMapper.invalid("Cannot post an accrual journal: run period is missing.");
            }
            try {
                return YearMonth.of(year, month).atEndOfMonth();
            } catch (DateTimeException ex) {
                throw PayrollMapper.invalid("Cannot post an accrual journal: run period "
                        + year + "-" + month + " is invalid.");
            }
        }
        return run.getPaidAt() != null ? run.getPaidAt().toLocalDate() : LocalDate.now();
    }

    /** Narration: pre-T10 text plus the basis suffix (" — Accrual basis" / " — Cash basis"). */
    private static String narration(PayrollRun run, JournalTiming timing) {
        String prefix = "Payroll journal period ";
        String suffix = String.format(Locale.ROOT, "%04d-%02d run %s",
                run.getPeriodYear() == null ? 0 : run.getPeriodYear(),
                run.getPeriodMonth() == null ? 0 : run.getPeriodMonth(), run.getId());
        String basis = timing == JournalTiming.ACCRUAL ? " — Accrual basis" : " — Cash basis";
        String text = prefix + suffix + basis;
        return text.length() > 255 ? text.substring(0, 255) : text;
    }

    private static PayrollJournalResponse toResponse(PayrollJournal journal,
                                                     List<PayrollJournalLineResponse> lines) {
        return toResponse(journal, lines, null);
    }

    private static PayrollJournalResponse toResponse(PayrollJournal journal,
                                                     List<PayrollJournalLineResponse> lines,
                                                     PayrollJournalReversalResponse reversal) {
        return new PayrollJournalResponse(journal.getId(), journal.getPayrollRunId(),
                journal.getJournalDate(), journal.getNarration(), journal.getTotalDebit(),
                journal.getTotalCredit(), journal.getCreatedBy(), journal.getStatus(),
                normalizedTiming(journal),
                journal.getCreatedAt(), List.copyOf(lines),
                journal.getReversesJournalId(), journal.isReversal(), reversal);
    }

    /** Legacy rows / in-memory fixtures without a timing read CASH (V29 DEFAULT). */
    private static String normalizedTiming(PayrollJournal journal) {
        String timing = PayrollMapper.trimToNull(journal.getTiming());
        return timing == null ? JournalTiming.CASH.name() : timing.toUpperCase(Locale.ROOT);
    }

    /** V2 nested reversal summary (id/date/narration/totals) of a reversal header. */
    private static PayrollJournalReversalResponse toReversalResponse(PayrollJournal reversal) {
        return new PayrollJournalReversalResponse(reversal.getId(), reversal.getJournalDate(),
                reversal.getNarration(), reversal.getTotalDebit(), reversal.getTotalCredit());
    }

    private static PayrollJournalLineResponse toLineResponse(PayrollJournalLine line) {
        return new PayrollJournalLineResponse(line.getId(), line.getJournalId(), line.getAccountCode(),
                line.getAccountName(), line.getDebit(), line.getCredit(), line.getComponentKey(),
                line.getEmployeeId(), line.getSortOrder());
    }
}
