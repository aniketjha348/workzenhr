package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExpenseClaimServiceImplTest {

    private ExpenseClaimRepository repository;
    private ExpenseClaimServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(ExpenseClaimRepository.class);
        service = new ExpenseClaimServiceImpl(repository);
        when(repository.save(any(ExpenseClaim.class))).thenAnswer(inv -> {
            ExpenseClaim claim = inv.getArgument(0);
            if (claim.getId() == null) {
                claim.setId("claim-1");
            }
            return claim;
        });
        // Issue #115 guarded companion writes (workflow entry timestamp and
        // payroll hand-off): happy path wins the guard.
        when(repository.markSubmitted(anyString(), anyString(), any(Instant.class))).thenReturn(1);
        when(repository.updatePayrollInclusion(anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.nullable(String.class))).thenReturn(1);
    }

    private static ExpenseActorContext employeeCtx() {
        return new ExpenseActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("expenses:request"));
    }

    private static ExpenseActorContext approverCtx() {
        return new ExpenseActorContext("tenant-1", "approver@example.com", "DEPT_MANAGER", "user-9", "emp-hr",
                List.of("expenses:approve"));
    }

    private static ExpenseActorContext readAllCtx() {
        return new ExpenseActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr", "emp-hr",
                List.of("expenses:read_all"));
    }

    private static String today() {
        return LocalDate.now().toString();
    }

    private static ExpenseClaim claim(String status, String employeeId) {
        ExpenseClaim claim = new ExpenseClaim();
        claim.setId("claim-1");
        claim.setTenantId("tenant-1");
        claim.setEmployeeId(employeeId);
        claim.setTitle("Client travel");
        claim.setCategory("TRAVEL");
        claim.setExpenseDate(today());
        claim.setAmount(new BigDecimal("500.00"));
        claim.setStatus(status);
        claim.setCreatedAt(Instant.now());
        return claim;
    }

    private static CreateExpenseClaimRequest createRequest(BigDecimal amount, Boolean submit) {
        return new CreateExpenseClaimRequest(
                "Client travel", null, today(), amount, "Train fare", "receipt.pdf", submit);
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Test
    void createHappyCapturesTenantAndEmployeeAndDefaultsCategory() {
        ExpenseClaimDTO dto = service.createExpenseClaim(employeeCtx(), createRequest(new BigDecimal("1250.50"), false));

        ArgumentCaptor<ExpenseClaim> captor = ArgumentCaptor.forClass(ExpenseClaim.class);
        verify(repository).save(captor.capture());
        ExpenseClaim saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("emp-1", saved.getEmployeeId());
        assertEquals("OTHER", saved.getCategory());
        assertEquals(ExpenseClaim.STATUS_DRAFT, saved.getStatus());
        assertEquals(0, new BigDecimal("1250.50").compareTo(saved.getAmount()));
        assertEquals(today(), saved.getExpenseDate());

        assertEquals("claim-1", dto.id());
        assertEquals("emp-1", dto.employeeId());
        assertEquals("OTHER", dto.category());
        assertEquals(ExpenseClaim.STATUS_DRAFT, dto.status());
    }

    @Test
    void createWithoutSubmitFalseIsSubmitted() {
        ExpenseClaimDTO dto = service.createExpenseClaim(employeeCtx(), createRequest(new BigDecimal("10.00"), null));
        assertEquals(ExpenseClaim.STATUS_SUBMITTED, dto.status());
    }

    @Test
    void createZeroAmountRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createExpenseClaim(employeeCtx(), createRequest(BigDecimal.ZERO, false)));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verify(repository, never()).save(any(ExpenseClaim.class));
    }

    @Test
    void createNegativeAmountRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createExpenseClaim(employeeCtx(), createRequest(new BigDecimal("-5.00"), false)));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verify(repository, never()).save(any(ExpenseClaim.class));
    }

    @Test
    void createAmountWithMoreThanTwoDecimalPlacesRejected() {
        assertThrows(BusinessException.class,
                () -> service.createExpenseClaim(employeeCtx(), createRequest(new BigDecimal("10.505"), false)));
        verify(repository, never()).save(any(ExpenseClaim.class));
    }

    @Test
    void createFutureExpenseDateRejected() {
        String future = LocalDate.now().plusDays(1).toString();
        CreateExpenseClaimRequest body = new CreateExpenseClaimRequest(
                "Future trip", "TRAVEL", future, new BigDecimal("10.00"), null, null, false);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createExpenseClaim(employeeCtx(), body));
        assertEquals("INVALID_EXPENSE_DATE", ex.errorCode());
        assertEquals(422, ex.status());
        verify(repository, never()).save(any(ExpenseClaim.class));
    }

    @Test
    void createWithoutEmployeeProfileRejected() {
        ExpenseActorContext noProfile = new ExpenseActorContext(
                "tenant-1", "x@example.com", "EMPLOYEE", "user-x", null, List.of("expenses:request"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createExpenseClaim(noProfile, createRequest(new BigDecimal("10.00"), false)));
        assertEquals("NO_EMPLOYEE_PROFILE", ex.errorCode());
        verify(repository, never()).save(any(ExpenseClaim.class));
    }

    // ------------------------------------------------------------------
    // Get
    // ------------------------------------------------------------------

    @Test
    void getByOwnerReturnsClaim() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_DRAFT, "emp-1")));
        ExpenseClaimDTO dto = service.getExpenseClaim(employeeCtx(), "claim-1");
        assertEquals("claim-1", dto.id());
        assertEquals(ExpenseClaim.STATUS_DRAFT, dto.status());
    }

    @Test
    void getMissingClaimThrowsNotFound() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("missing", "tenant-1"))
                .thenReturn(Optional.empty());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getExpenseClaim(employeeCtx(), "missing"));
        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
    }

    @Test
    void getOthersDraftByNonPrivilegedActorForbidden() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_DRAFT, "emp-2")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getExpenseClaim(employeeCtx(), "claim-1"));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        assertEquals(403, ex.status());
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Test
    void approveSelfClaimRejected() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1")));
        // Approver ctx whose employeeId matches the claimant (holds approve + owns the claim).
        ExpenseActorContext selfApprover = new ExpenseActorContext(
                "tenant-1", "emp@example.com", "DEPT_MANAGER", "user-1", "emp-1",
                List.of("expenses:request", "expenses:approve"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.applyExpenseClaimAction(selfApprover, "claim-1",
                        new ExpenseClaimActionRequest("approve", null)));
        assertEquals("SELF_APPROVAL", ex.errorCode());
        assertEquals(403, ex.status());
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    void requestOnlyHolderCannotApproveAnotherEmployeesClaim() {
        // SEC-02: the default EMPLOYEE role holds expenses:request; that must
        // never be enough to decide (approve/reject/reimburse) someone else's claim.
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_SUBMITTED, "emp-other")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                        new ExpenseClaimActionRequest("approve", null)));

        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        assertEquals(403, ex.status());
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    void ownerWildcardCanDecideClaims() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("SUBMITTED"), eq("APPROVED"),
                eq("owner@example.com"), isNull(), any(Instant.class), isNull()))
                .thenReturn(1);
        ExpenseActorContext ownerCtx = new ExpenseActorContext(
                "tenant-1", "owner@example.com", "OWNER", "user-owner", "emp-owner",
                List.of("*"));

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(ownerCtx, "claim-1",
                new ExpenseClaimActionRequest("approve", null));

        assertEquals(ExpenseClaim.STATUS_APPROVED, dto.status());
    }

    @Test
    void approveDraftRejectedAsConflict() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_DRAFT, "emp-1")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.applyExpenseClaimAction(approverCtx(), "claim-1",
                        new ExpenseClaimActionRequest("approve", null)));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    void approveHappyTransitionsSubmittedToApproved() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("SUBMITTED"), eq("APPROVED"),
                eq("approver@example.com"), eq("looks good"), any(Instant.class), isNull()))
                .thenReturn(1);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("approve", " looks good "));

        assertEquals(ExpenseClaim.STATUS_APPROVED, dto.status());
        assertEquals("approver@example.com", dto.approverEmail());
        assertEquals("looks good", dto.reviewNote());
        assertNotNull(dto.decidedAt());
        assertNull(dto.reimbursedAt());
    }

    @Test
    void reimburseHappyTransitionsApprovedToReimbursed() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_APPROVED, "emp-1");
        claim.setApproverEmail("approver@example.com");
        claim.setReviewNote("ok");
        Instant decidedAt = Instant.parse("2026-12-01T10:00:00Z");
        claim.setDecidedAt(decidedAt);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("APPROVED"), eq("REIMBURSED"),
                eq("approver@example.com"), eq("ok"), eq(decidedAt), any(Instant.class)))
                .thenReturn(1);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("reimburse", null));

        assertEquals(ExpenseClaim.STATUS_REIMBURSED, dto.status());
        assertNotNull(dto.reimbursedAt());
        assertEquals("approver@example.com", dto.approverEmail());
        assertEquals(decidedAt, dto.decidedAt());
    }

    @Test
    void submitHappyTransitionsDraftToSubmitted() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("DRAFT"), eq("SUBMITTED"),
                isNull(), isNull(), isNull(), isNull()))
                .thenReturn(1);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                new ExpenseClaimActionRequest("submit", null));

        assertEquals(ExpenseClaim.STATUS_SUBMITTED, dto.status());
    }

    @Test
    void resubmitRejectedClaimClearsDecision() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_REJECTED, "emp-1");
        claim.setApproverEmail("approver@example.com");
        claim.setReviewNote("missing receipt");
        claim.setDecidedAt(Instant.parse("2026-12-01T10:00:00Z"));
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("REJECTED"), eq("SUBMITTED"),
                isNull(), isNull(), isNull(), isNull()))
                .thenReturn(1);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                new ExpenseClaimActionRequest("submit", null));

        assertEquals(ExpenseClaim.STATUS_SUBMITTED, dto.status());
        assertNull(dto.approverEmail());
        assertNull(dto.reviewNote());
        assertNull(dto.decidedAt());
    }

    @Test
    void submitByNonOwnerForbidden() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_DRAFT, "emp-2")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                        new ExpenseClaimActionRequest("submit", null)));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    // ------------------------------------------------------------------
    // Delete
    // ------------------------------------------------------------------

    @Test
    void deleteNonDraftRejected() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteExpenseClaim(employeeCtx(), "claim-1"));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        verify(repository, never()).softDeleteDraft(anyString(), anyString(), anyString(), any());
    }

    @Test
    void deleteDraftHappyUsesGuardedSoftDelete() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim(ExpenseClaim.STATUS_DRAFT, "emp-1")));
        when(repository.softDeleteDraft(eq("claim-1"), eq("tenant-1"), eq("emp-1"), any(Instant.class)))
                .thenReturn(1);

        service.deleteExpenseClaim(employeeCtx(), "claim-1");

        verify(repository).softDeleteDraft(eq("claim-1"), eq("tenant-1"), eq("emp-1"), any(Instant.class));
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Test
    void listMineScopeCapturesEmployeeQueryAndPersonalStats() {
        ExpenseClaim mine = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        Page<ExpenseClaim> page = new PageImpl<>(List.of(mine), PageRequest.of(0, 20), 1);
        when(repository.findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-1"), eq("SUBMITTED"), any(Pageable.class))).thenReturn(page);
        when(repository.countByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-1"), eq("SUBMITTED"))).thenReturn(2L);
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(
                eq("tenant-1"), eq("emp-1"), eq("SUBMITTED"))).thenReturn(new BigDecimal("100.00"));
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(
                eq("tenant-1"), eq("emp-1"), eq("APPROVED"))).thenReturn(new BigDecimal("300.00"));
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(
                eq("tenant-1"), eq("emp-1"), eq("REIMBURSED"))).thenReturn(new BigDecimal("400.00"));

        ExpenseClaimListResponse response = service.listExpenseClaims(employeeCtx(),
                new ExpenseListQuery("mine", "SUBMITTED", 1, 20));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-1"), eq("SUBMITTED"), captor.capture());
        assertEquals(0, captor.getValue().getPageNumber());
        assertEquals(20, captor.getValue().getPageSize());
        assertEquals(Sort.Direction.DESC, captor.getValue().getSort().getOrderFor("createdAt").getDirection());

        assertEquals(1, response.rows().size());
        assertEquals(1L, response.total());
        assertEquals(1, response.page());
        assertEquals(20, response.pageSize());
        assertEquals(2L, response.stats().myPending());
        assertEquals(0, new BigDecimal("100.00").compareTo(response.stats().myPendingAmount()));
        assertEquals(0, new BigDecimal("300.00").compareTo(response.stats().myApprovedAmount()));
        assertEquals(0, new BigDecimal("400.00").compareTo(response.stats().myReimbursedAmount()));
        // No read_all/approve permission: workspace stats stay null (TS optional fields).
        assertNull(response.stats().allPending());
        assertNull(response.stats().allPendingAmount());
        assertNull(response.stats().allSubmittedCount());
    }

    @Test
    void listAllScopeCapturesTenantQueryAndWorkspaceStats() {
        ExpenseClaim other = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-2");
        Page<ExpenseClaim> page = new PageImpl<>(List.of(other), PageRequest.of(0, 20), 1);
        when(repository.findByTenantIdAndDeletedAtIsNull(eq("tenant-1"), any(Pageable.class))).thenReturn(page);
        when(repository.countByTenantIdAndStatusAndDeletedAtIsNull(eq("tenant-1"), eq("SUBMITTED"))).thenReturn(5L);
        when(repository.countByTenantIdAndStatusInAndDeletedAtIsNull(eq("tenant-1"), anyCollection())).thenReturn(9L);
        when(repository.sumAmountByTenantIdAndStatus(eq("tenant-1"), eq("SUBMITTED")))
                .thenReturn(new BigDecimal("500.00"));
        when(repository.sumAmountByTenantIdAndStatus(eq("tenant-1"), eq("APPROVED")))
                .thenReturn(new BigDecimal("700.00"));
        when(repository.sumAmountByTenantIdAndStatus(eq("tenant-1"), eq("REIMBURSED")))
                .thenReturn(new BigDecimal("900.00"));
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(anyString(), anyString(), anyString()))
                .thenReturn(BigDecimal.ZERO);

        ExpenseClaimListResponse response = service.listExpenseClaims(readAllCtx(),
                new ExpenseListQuery("all", null, 1, 20));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByTenantIdAndDeletedAtIsNull(eq("tenant-1"), captor.capture());
        assertEquals(0, captor.getValue().getPageNumber());

        assertEquals(1, response.rows().size());
        assertEquals(1L, response.total());
        assertEquals(5L, response.stats().allPending());
        assertEquals(0, new BigDecimal("500.00").compareTo(response.stats().allPendingAmount()));
        assertEquals(0, new BigDecimal("700.00").compareTo(response.stats().allApprovedAmount()));
        assertEquals(9L, response.stats().allSubmittedCount());
        assertEquals(0, new BigDecimal("900.00").compareTo(response.stats().allReimbursedAmount()));
        verify(repository).countByTenantIdAndStatusInAndDeletedAtIsNull(eq("tenant-1"),
                eq(List.of("SUBMITTED", "APPROVED", "REJECTED", "REIMBURSED")));
    }

    @Test
    void listAllWithoutPermissionFallsBackToMine() {
        Page<ExpenseClaim> page = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-1"), any(Pageable.class))).thenReturn(page);
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(anyString(), anyString(), anyString()))
                .thenReturn(BigDecimal.ZERO);

        ExpenseClaimListResponse response = service.listExpenseClaims(employeeCtx(),
                new ExpenseListQuery("all", null, null, null));

        verify(repository).findByTenantIdAndEmployeeIdAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-1"), any(Pageable.class));
        verify(repository, never()).findByTenantIdAndDeletedAtIsNull(anyString(), any(Pageable.class));
        assertTrue(response.rows().isEmpty());
        assertEquals(20, response.pageSize());
    }

    @Test
    void listApproveOnlyExplicitDraftFilterIsEmpty() {
        ExpenseClaimListResponse response = service.listExpenseClaims(approverCtx(),
                new ExpenseListQuery("all", "DRAFT", 1, 20));

        assertTrue(response.rows().isEmpty());
        assertEquals(0L, response.total());
        verify(repository, never()).findByTenantIdAndStatusAndDeletedAtIsNull(
                anyString(), anyString(), any(Pageable.class));
        verify(repository, never()).findByTenantIdAndStatusNotAndDeletedAtIsNull(
                anyString(), anyString(), any(Pageable.class));
    }

    @Test
    void listApproveOnlyWithoutStatusExcludesDrafts() {
        ExpenseClaim submitted = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-2");
        Page<ExpenseClaim> page = new PageImpl<>(List.of(submitted), PageRequest.of(0, 20), 1);
        when(repository.findByTenantIdAndStatusNotAndDeletedAtIsNull(
                eq("tenant-1"), eq("DRAFT"), any(Pageable.class))).thenReturn(page);
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(anyString(), anyString(), anyString()))
                .thenReturn(BigDecimal.ZERO);
        when(repository.sumAmountByTenantIdAndStatus(anyString(), anyString())).thenReturn(BigDecimal.ZERO);

        ExpenseClaimListResponse response = service.listExpenseClaims(approverCtx(),
                new ExpenseListQuery("all", null, 1, 20));

        verify(repository).findByTenantIdAndStatusNotAndDeletedAtIsNull(
                eq("tenant-1"), eq("DRAFT"), any(Pageable.class));
        assertEquals(1, response.rows().size());
        assertEquals(ExpenseClaim.STATUS_SUBMITTED, response.rows().get(0).status());
        // Approve-only callers do get workspace stats (TS canReadAllScope).
        assertNotNull(response.stats().allPending());
    }

    @Test
    void listMineWithoutEmployeeProfileIsEmpty() {
        ExpenseActorContext noProfile = new ExpenseActorContext(
                "tenant-1", "x@example.com", "EMPLOYEE", "user-x", null, List.of("expenses:request"));
        ExpenseClaimListResponse response = service.listExpenseClaims(noProfile,
                new ExpenseListQuery("mine", null, 1, 20));
        assertTrue(response.rows().isEmpty());
        assertEquals(0L, response.total());
        assertEquals(0L, response.stats().myPending());
    }

    // ---------------------------------------------------------------- side effects

    @Test
    void approverDecisionNotifiesClaimantAndAudits() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("SUBMITTED"), eq("REJECTED"),
                eq("approver@example.com"), eq("missing receipt"), any(Instant.class), isNull()))
                .thenReturn(1);
        EmployeeNotificationPort notifications = mock(EmployeeNotificationPort.class);
        TenantAuditPort audit = mock(TenantAuditPort.class);
        ExpenseClaimServiceImpl withHooks = new ExpenseClaimServiceImpl(repository, notifications, audit);

        withHooks.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("reject", "missing receipt"));

        ArgumentCaptor<EmployeeNotification> notice = ArgumentCaptor.forClass(EmployeeNotification.class);
        verify(notifications).notifyEmployee(notice.capture());
        assertEquals("tenant-1", notice.getValue().tenantId());
        assertEquals("emp-1", notice.getValue().employeeId());
        assertTrue(notice.getValue().title().contains("rejected"));
        verify(audit).write(eq("tenant-1"), eq("approver@example.com"), any(), eq("expense.claim.reject"),
                eq("EXPENSE_CLAIM"), eq("claim-1"), any(), any());
    }

    @Test
    void claimantSubmitDoesNotNotifyThemselves() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("DRAFT"), eq("SUBMITTED"),
                any(), any(), any(), any())).thenReturn(1);
        EmployeeNotificationPort notifications = mock(EmployeeNotificationPort.class);
        ExpenseClaimServiceImpl withHooks = new ExpenseClaimServiceImpl(repository, notifications, null);

        withHooks.applyExpenseClaimAction(employeeCtx(), "claim-1",
                new ExpenseClaimActionRequest("submit", null));

        verify(notifications, never()).notifyEmployee(any());
    }

    @Test
    void failingNotificationNeverFailsTheDecision() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("SUBMITTED"), eq("APPROVED"),
                any(), any(), any(), any())).thenReturn(1);
        EmployeeNotificationPort notifications = mock(EmployeeNotificationPort.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("mail down"))
                .when(notifications).notifyEmployee(any());
        ExpenseClaimServiceImpl withHooks = new ExpenseClaimServiceImpl(repository, notifications, null);

        ExpenseClaimDTO dto = withHooks.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("approve", null));

        assertEquals(ExpenseClaim.STATUS_APPROVED, dto.status());
    }

    // ---------------------------------------------------------------- issue #115 depth

    @Test
    void createSubmittedStampsTheWorkflowEntryTimestamp() {
        service.createExpenseClaim(employeeCtx(), createRequest(new BigDecimal("10.00"), true));

        ArgumentCaptor<ExpenseClaim> captor = ArgumentCaptor.forClass(ExpenseClaim.class);
        verify(repository).save(captor.capture());
        assertNotNull(captor.getValue().getSubmittedAt());
    }

    @Test
    void createDraftLeavesTheWorkflowEntryTimestampEmpty() {
        service.createExpenseClaim(employeeCtx(), createRequest(new BigDecimal("10.00"), false));

        ArgumentCaptor<ExpenseClaim> captor = ArgumentCaptor.forClass(ExpenseClaim.class);
        verify(repository).save(captor.capture());
        assertNull(captor.getValue().getSubmittedAt());
    }

    @Test
    void submitBlocksWhenThePolicyRequiresAReceiptAndNoneIsAttached() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        ExpensePolicyService policy = mock(ExpensePolicyService.class);
        org.mockito.Mockito.doThrow(new BusinessException("RECEIPT_REQUIRED", 422, "receipt required"))
                .when(policy).assertReceiptGate(any(), eq("TRAVEL"), eq(false));
        service.setExpensePolicyService(policy);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                        new ExpenseClaimActionRequest("submit", null)));

        assertEquals("RECEIPT_REQUIRED", ex.errorCode());
        assertEquals(422, ex.status());
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    void submitPassesTheReceiptGateWhenAReceiptIsAttached() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT, "emp-1");
        claim.setReceiptKey("tenant-1/receipt.pdf");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(eq("claim-1"), eq("tenant-1"), eq("DRAFT"), eq("SUBMITTED"),
                any(), any(), any(), any())).thenReturn(1);
        ExpensePolicyService policy = mock(ExpensePolicyService.class);
        service.setExpensePolicyService(policy);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                new ExpenseClaimActionRequest("submit", null));

        assertEquals(ExpenseClaim.STATUS_SUBMITTED, dto.status());
        verify(policy).assertReceiptGate(any(), eq("TRAVEL"), eq(true));
        verify(repository).markSubmitted(eq("claim-1"), eq("tenant-1"), any(Instant.class));
        assertNotNull(dto.submittedAt());
    }

    @Test
    void reimburseRecordsThePayrollHandOff() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_APPROVED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any())).thenReturn(1);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("reimburse", null, true, "2027-01"));

        verify(repository).updatePayrollInclusion("claim-1", "tenant-1", true, "2027-01");
        assertTrue(Boolean.TRUE.equals(dto.includeInPayroll()));
        assertEquals("2027-01", dto.payrollMonth());
    }

    @Test
    void reimburseWithoutPayrollClearsAnyMonth() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_APPROVED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));
        when(repository.transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any())).thenReturn(1);

        service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("reimburse", null, false, "2027-01"));

        verify(repository).updatePayrollInclusion("claim-1", "tenant-1", false, null);
    }

    @Test
    void reimburseWithPayrollInclusionRequiresAMonth() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_APPROVED, "emp-1");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1")).thenReturn(Optional.of(claim));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.applyExpenseClaimAction(approverCtx(), "claim-1",
                        new ExpenseClaimActionRequest("reimburse", null, true, null)));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    void workspaceListNarrowsToOneEmployee() {
        Page<ExpenseClaim> page = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-2"), any(Pageable.class))).thenReturn(page);
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus(anyString(), anyString(), anyString()))
                .thenReturn(BigDecimal.ZERO);
        when(repository.sumAmountByTenantIdAndStatus(anyString(), anyString())).thenReturn(BigDecimal.ZERO);

        service.listExpenseClaims(readAllCtx(), new ExpenseListQuery("all", null, "emp-2", 1, 20));

        verify(repository).findByTenantIdAndEmployeeIdAndDeletedAtIsNull(
                eq("tenant-1"), eq("emp-2"), any(Pageable.class));
        verify(repository, never()).findByTenantIdAndDeletedAtIsNull(anyString(), any(Pageable.class));
    }
}
