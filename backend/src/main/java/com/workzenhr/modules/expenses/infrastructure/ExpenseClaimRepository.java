package com.workzenhr.modules.expenses.infrastructure;

import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

/**
 * Spring Data port of {@code expense-claim.repository.server.ts}.
 *
 * <p>Every query is tenant-scoped and excludes soft-deleted rows
 * ({@code deletedAt is null}), mirroring the TS repository. The TS
 * {@code include: { employee: true }} join has no equivalent here: employee
 * name/code are resolved by the service implementation via a cross-module
 * contract, not a JPA association to another module's entity.
 */
public interface ExpenseClaimRepository extends JpaRepository<ExpenseClaim, String> {

    Optional<ExpenseClaim> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    Page<ExpenseClaim> findByTenantIdAndDeletedAtIsNull(String tenantId, Pageable pageable);

    Page<ExpenseClaim> findByTenantIdAndEmployeeIdAndDeletedAtIsNull(
            String tenantId, String employeeId, Pageable pageable);

    Page<ExpenseClaim> findByTenantIdAndStatusAndDeletedAtIsNull(
            String tenantId, String status, Pageable pageable);

    Page<ExpenseClaim> findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
            String tenantId, String employeeId, String status, Pageable pageable);

    /**
     * Approve-only queue without a status filter: every status except
     * {@code status} (callers pass DRAFT), mirroring the TS
     * {@code { not: "DRAFT" }} where-clause for approve-only list calls.
     */
    Page<ExpenseClaim> findByTenantIdAndStatusNotAndDeletedAtIsNull(
            String tenantId, String status, Pageable pageable);

    /** Approve-only queue narrowed to one employee (same DRAFT exclusion). */
    Page<ExpenseClaim> findByTenantIdAndEmployeeIdAndStatusNotAndDeletedAtIsNull(
            String tenantId, String employeeId, String status, Pageable pageable);

    /**
     * Committed spend for one employee/category in a period (month or year
     * prefix of the stored {@code YYYY-MM-DD} expense date). Only claims that
     * entered the workflow count: DRAFT and REJECTED rows never consume a
     * policy limit.
     */
    @Query("select coalesce(sum(e.amount), 0) from ExpenseClaim e "
            + "where e.tenantId = :tenantId and e.employeeId = :employeeId "
            + "and e.category = :category and e.status in :statuses "
            + "and e.deletedAt is null and e.expenseDate like :prefix")
    BigDecimal sumCommittedAmountForPeriod(
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId,
            @Param("category") String category,
            @Param("statuses") Collection<String> statuses,
            @Param("prefix") String prefix);

    /** Records the first entry into the workflow (guarded on the SUBMITTED status). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ExpenseClaim e set e.submittedAt = :submittedAt "
            + "where e.id = :id and e.tenantId = :tenantId "
            + "and e.deletedAt is null and e.status = 'SUBMITTED'")
    int markSubmitted(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("submittedAt") Instant submittedAt);

    /**
     * Finance hand-off recorded after the reimbursement transition: whether
     * the payout rides the payroll run and for which month. Guarded on the
     * REIMBURSED status so a concurrent change rolls the whole action back.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ExpenseClaim e set e.includeInPayroll = :includeInPayroll, "
            + "e.payrollMonth = :payrollMonth "
            + "where e.id = :id and e.tenantId = :tenantId "
            + "and e.deletedAt is null and e.status = 'REIMBURSED'")
    int updatePayrollInclusion(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("includeInPayroll") boolean includeInPayroll,
            @Param("payrollMonth") String payrollMonth);

    long countByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
            String tenantId, String employeeId, String status);

    long countByTenantIdAndStatusAndDeletedAtIsNull(String tenantId, String status);

    long countByTenantIdAndStatusInAndDeletedAtIsNull(String tenantId, Collection<String> statuses);

    @Query("select coalesce(sum(e.amount), 0) from ExpenseClaim e "
            + "where e.tenantId = :tenantId and e.employeeId = :employeeId "
            + "and e.status = :status and e.deletedAt is null")
    BigDecimal sumAmountByTenantIdAndEmployeeIdAndStatus(
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId,
            @Param("status") String status);

    @Query("select coalesce(sum(e.amount), 0) from ExpenseClaim e "
            + "where e.tenantId = :tenantId and e.status = :status and e.deletedAt is null")
    BigDecimal sumAmountByTenantIdAndStatus(
            @Param("tenantId") String tenantId,
            @Param("status") String status);

    /**
     * Status-guarded transition ({@code transitionExpenseClaim} in TS): the
     * update only applies when the row is still in {@code expectedStatus}, so
     * concurrent decisions cannot both win. Returns the affected row count.
     *
     * <p>Callers must pass the values to persist for every column touched:
     * for submit pass the claim's existing approver/review/decided/reimbursed
     * values (normally all null); for approve/reject pass the actor email,
     * review note and {@code decidedAt}; for reimburse pass the existing
     * approver/review/decided values plus the new {@code reimbursedAt}.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ExpenseClaim e set e.status = :newStatus, "
            + "e.approverEmail = :approverEmail, e.reviewNote = :reviewNote, "
            + "e.decidedAt = :decidedAt, e.reimbursedAt = :reimbursedAt "
            + "where e.id = :id and e.tenantId = :tenantId "
            + "and e.deletedAt is null and e.status = :expectedStatus")
    int transitionStatus(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("expectedStatus") String expectedStatus,
            @Param("newStatus") String newStatus,
            @Param("approverEmail") String approverEmail,
            @Param("reviewNote") String reviewNote,
            @Param("decidedAt") Instant decidedAt,
            @Param("reimbursedAt") Instant reimbursedAt);

    /**
     * Guarded soft-delete of an owned DRAFT ({@code softDeleteDraftExpenseClaim}
     * in TS): only applies while the claim is still a draft owned by
     * {@code employeeId}. Returns the affected row count.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ExpenseClaim e set e.deletedAt = :deletedAt "
            + "where e.id = :id and e.tenantId = :tenantId and e.employeeId = :employeeId "
            + "and e.deletedAt is null and e.status = 'DRAFT'")
    int softDeleteDraft(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId,
            @Param("deletedAt") Instant deletedAt);
}
