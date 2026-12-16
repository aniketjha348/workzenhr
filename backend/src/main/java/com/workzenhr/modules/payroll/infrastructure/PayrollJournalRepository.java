package com.workzenhr.modules.payroll.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.PayrollJournal;

/**
 * Payroll GL journal headers (V21; reversal-aware since slice U2/V31).
 * All reads are tenant-scoped. V31 replaces the V21 one-journal-per-run
 * unique with two partial uniques — one ORIGINAL per run
 * ({@code reverses_journal_id IS NULL}) and at most one REVERSAL per
 * original — so run lookups must say which kind they want: the service
 * reads the original for get/regenerate and the reversal (by its
 * {@code reversesJournalId}) for the already-reversed guard. The old
 * unfiltered {@code findByTenantIdAndPayrollRunId} (Optional) is gone:
 * with a reversal present it could no longer return a single row.
 */
public interface PayrollJournalRepository extends JpaRepository<PayrollJournal, String> {

    /** The run's original journal (never its reversal). */
    Optional<PayrollJournal> findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNull(
            String tenantId, String payrollRunId);

    /** The run's reversal journal, when the accrual original has been reversed. */
    Optional<PayrollJournal> findByTenantIdAndPayrollRunIdAndReversesJournalIdIsNotNull(
            String tenantId, String payrollRunId);

    /** The (at most one) reversal of the given original journal. */
    Optional<PayrollJournal> findByTenantIdAndReversesJournalId(
            String tenantId, String reversesJournalId);

    /**
     * Slice W1: one journal (original or reversal) by id, tenant-scoped —
     * a foreign-tenant journal reads as absent (404) exactly like an
     * unknown id. Powers the sync-payload {@code ?journalId=} override
     * that syncs a reversal by its own id.
     */
    Optional<PayrollJournal> findByTenantIdAndId(String tenantId, String id);

    /**
     * Slice V2 date-range export: every journal (originals AND reversals)
     * dated within {@code [from, to]} (BETWEEN is inclusive on both ends),
     * oldest first. Reversal lines mirror their originals, so callers that
     * sum amounts must use the originals-only finder below (or filter on
     * {@code reversesJournalId}) to avoid double-counting.
     */
    List<PayrollJournal> findByTenantIdAndJournalDateBetweenOrderByJournalDateAscCreatedAtAsc(
            String tenantId, LocalDate from, LocalDate to);

    /** Slice V2 date-range export, originals only ({@code reversesJournalId IS NULL}). */
    List<PayrollJournal> findByTenantIdAndJournalDateBetweenAndReversesJournalIdIsNullOrderByJournalDateAscCreatedAtAsc(
            String tenantId, LocalDate from, LocalDate to);
}
