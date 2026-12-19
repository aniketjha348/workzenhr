package com.workzenhr.modules.expenses.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Expense claim ↔ approvals engine wiring: submitting starts the configured
 * EXPENSE chain, an intermediate approval keeps the claim SUBMITTED, and only
 * the engine's final answer performs the status transition. The engine itself
 * is covered by the approvals tests; here it is a stub port.
 */
class ExpenseApprovalChainWiringTest {

    private ExpenseClaimRepository repository;
    private ApprovalChainPort chainPort;
    private EmployeeDirectoryPort directory;
    private ExpenseClaimServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        repository = mock(ExpenseClaimRepository.class);
        chainPort = mock(ApprovalChainPort.class);
        directory = mock(EmployeeDirectoryPort.class);
        ObjectProvider<ApprovalChainPort> chainProvider = mock(ObjectProvider.class);
        when(chainProvider.getIfAvailable()).thenReturn(chainPort);
        ObjectProvider<EmployeeDirectoryPort> directoryProvider = mock(ObjectProvider.class);
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        service = new ExpenseClaimServiceImpl(repository, null, null, chainProvider, directoryProvider);
        when(repository.save(any(ExpenseClaim.class))).thenAnswer(inv -> {
            ExpenseClaim claim = inv.getArgument(0);
            if (claim.getId() == null) {
                claim.setId("claim-1");
            }
            return claim;
        });
        when(repository.transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any())).thenReturn(1);
        when(repository.markSubmitted(anyString(), anyString(), any(Instant.class))).thenReturn(1);
    }

    private static ExpenseActorContext employeeCtx() {
        return new ExpenseActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("expenses:request"));
    }

    private static ExpenseActorContext approverCtx() {
        return new ExpenseActorContext("tenant-1", "approver@example.com", "DEPT_MANAGER", "user-9", "emp-hr",
                List.of("expenses:approve"));
    }

    private static ExpenseClaim claim(String status) {
        ExpenseClaim claim = new ExpenseClaim();
        claim.setId("claim-1");
        claim.setTenantId("tenant-1");
        claim.setEmployeeId("emp-1");
        claim.setTitle("Client travel");
        claim.setCategory("TRAVEL");
        claim.setExpenseDate(LocalDate.now().toString());
        claim.setAmount(new BigDecimal("500.00"));
        claim.setStatus(status);
        claim.setCreatedAt(Instant.now());
        return claim;
    }

    @Test
    void createWithSubmitNowStartsTheChainToo() {
        when(directory.departmentIdOf("tenant-1", "emp-1")).thenReturn(Optional.of("dept-1"));

        service.createExpenseClaim(employeeCtx(), new CreateExpenseClaimRequest(
                "Client travel", null, LocalDate.now().toString(), new BigDecimal("500.00"),
                "Train fare", "receipt.pdf", true));

        verify(chainPort).start(any(ApprovalChainPort.StartRequest.class));
    }

    @Test
    void submitStartsConfiguredChainWithDepartmentCriteria() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim));
        when(directory.departmentIdOf("tenant-1", "emp-1")).thenReturn(Optional.of("dept-1"));

        service.applyExpenseClaimAction(employeeCtx(), "claim-1",
                new ExpenseClaimActionRequest("submit", null));

        ArgumentCaptor<ApprovalChainPort.StartRequest> captor =
                ArgumentCaptor.forClass(ApprovalChainPort.StartRequest.class);
        verify(chainPort).start(captor.capture());
        ApprovalChainPort.StartRequest request = captor.getValue();
        assertEquals("EXPENSE", request.module());
        assertEquals("EXPENSE_CLAIM", request.entityType());
        assertEquals("claim-1", request.entityId());
        assertEquals("emp-1", request.employeeId());
        assertEquals("dept-1", request.departmentId());
    }

    @Test
    void intermediateApprovalKeepsClaimSubmitted() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim));
        when(chainPort.hasChain("tenant-1", "EXPENSE_CLAIM", "claim-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.CONTINUE, 2));

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("approve", "looks fine"));

        assertEquals(ExpenseClaim.STATUS_SUBMITTED, dto.status());
        assertTrue(dto.pendingApproval());
        assertEquals(2, dto.nextLevel());
        // No status write and no claimant notification until the chain finishes.
        verify(repository, never()).transitionStatus(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    void finalApprovalTransitionsToApproved() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim));
        when(chainPort.hasChain("tenant-1", "EXPENSE_CLAIM", "claim-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.APPROVED, null));

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("approve", null));

        assertEquals(ExpenseClaim.STATUS_APPROVED, dto.status());
        assertFalse(Boolean.TRUE.equals(dto.pendingApproval()));
        verify(repository).transitionStatus(eq("claim-1"), eq("tenant-1"),
                eq(ExpenseClaim.STATUS_SUBMITTED), eq(ExpenseClaim.STATUS_APPROVED),
                eq("approver@example.com"), any(), any(), any());
    }

    @Test
    void rejectionAtAnyLevelRejectsTheClaim() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim));
        when(chainPort.hasChain("tenant-1", "EXPENSE_CLAIM", "claim-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.REJECTED, null));

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("reject", "No receipt"));

        assertEquals(ExpenseClaim.STATUS_REJECTED, dto.status());
        ArgumentCaptor<ApprovalChainPort.DecisionRequest> captor =
                ArgumentCaptor.forClass(ApprovalChainPort.DecisionRequest.class);
        verify(chainPort).decide(captor.capture());
        assertEquals("reject", captor.getValue().action());
        assertEquals("No receipt", captor.getValue().note());
    }

    @Test
    void approvalWithoutConfiguredChainBehavesAsBefore() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim));
        when(chainPort.hasChain("tenant-1", "EXPENSE_CLAIM", "claim-1")).thenReturn(false);

        ExpenseClaimDTO dto = service.applyExpenseClaimAction(approverCtx(), "claim-1",
                new ExpenseClaimActionRequest("approve", null));

        assertEquals(ExpenseClaim.STATUS_APPROVED, dto.status());
        assertNull(dto.nextLevel());
        verify(chainPort, never()).decide(any());
    }
}
