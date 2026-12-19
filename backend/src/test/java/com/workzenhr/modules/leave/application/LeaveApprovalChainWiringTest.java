package com.workzenhr.modules.leave.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveRequestSegment;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestSegmentRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Leave ↔ approvals engine wiring: the request route starts the configured
 * chain on submit, only finalises when the engine says the chain is finished,
 * and closes pending steps on cancel. The engine itself is covered by the
 * approvals tests; here it is a stub port.
 */
class LeaveApprovalChainWiringTest {

    private LeaveRequestRepository requestRepository;
    private LeaveTypeRepository typeRepository;
    private LeaveBalanceRepository balanceRepository;
    private LeaveRequestSegmentRepository segmentRepository;
    private LeaveLedgerEntryRepository ledgerRepository;
    private ApprovalChainPort chainPort;
    private LeaveRequestServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        requestRepository = mock(LeaveRequestRepository.class);
        when(requestRepository.claimDecision(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(1);
        typeRepository = mock(LeaveTypeRepository.class);
        balanceRepository = mock(LeaveBalanceRepository.class);
        segmentRepository = mock(LeaveRequestSegmentRepository.class);
        ledgerRepository = mock(LeaveLedgerEntryRepository.class);
        chainPort = mock(ApprovalChainPort.class);
        ObjectProvider<ApprovalChainPort> chainProvider = mock(ObjectProvider.class);
        when(chainProvider.getIfAvailable()).thenReturn(chainPort);

        LeaveAccrualServiceImpl accrual =
                new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository);
        service = new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository, accrual,
                null, null, null, null, null, null, null, null, chainProvider);

        when(requestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any(LeaveLedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        when(segmentRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static LeaveActorContext employeeCtx() {
        return new LeaveActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("leave:request"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private static LeaveActorContext approverCtx() {
        return new LeaveActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr", "emp-hr",
                List.of("leave:approve", "leave:read_all"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private LeaveType paidType(int quota) {
        LeaveType t = new LeaveType();
        t.setId("type-1");
        t.setTenantId("tenant-1");
        t.setName("Casual");
        t.setAnnualQuota(quota);
        t.setIsPaid(true);
        t.setRequiresApproval(true);
        t.setCarryForward(false);
        t.setAccrualModel("UPFRONT");
        t.setAccrualAmount(BigDecimal.ZERO);
        return t;
    }

    private LeaveRequest pendingRequest(LeaveType type) {
        LeaveRequest r = new LeaveRequest();
        r.setId("req-1");
        r.setTenantId("tenant-1");
        r.setEmployeeId("emp-1");
        r.setLeaveType(type);
        r.setStartDate("2026-01-05");
        r.setEndDate("2026-01-09");
        r.setDays(BigDecimal.valueOf(5));
        r.setStatus("PENDING");
        return r;
    }

    private LeaveBalance balance(LeaveType type, int pending) {
        LeaveBalance b = new LeaveBalance();
        b.setTenantId("tenant-1");
        b.setEmployeeId("emp-1");
        b.setLeaveType(type);
        b.setYear(2026);
        b.setEntitled(BigDecimal.valueOf(12));
        b.setUsed(BigDecimal.ZERO);
        b.setPending(BigDecimal.valueOf(pending));
        b.setCarriedForward(BigDecimal.ZERO);
        return b;
    }

    @Test
    void submitStartsConfiguredChainWithRequestFacts() {
        LeaveType type = paidType(12);
        LeaveBalance balance = balance(type, 0);
        LocalDate start = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(7);
        while (start.getDayOfWeek().getValue() != 1) {
            start = start.plusDays(1);
        }
        LocalDate end = start.plusDays(4);
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(eq("tenant-1"), eq("emp-1"), any(),
                eq(start.toString()), eq(end.toString()))).thenReturn(Optional.empty());
        when(balanceRepository.findForUpdate(eq("tenant-1"), eq("emp-1"), eq("type-1"), any()))
                .thenReturn(Optional.of(balance));
        when(requestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> {
            LeaveRequest r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId("req-1");
            }
            return r;
        });

        service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", start.toString(), end.toString(), "Family trip"));

        ArgumentCaptor<ApprovalChainPort.StartRequest> captor =
                ArgumentCaptor.forClass(ApprovalChainPort.StartRequest.class);
        verify(chainPort).start(captor.capture());
        ApprovalChainPort.StartRequest request = captor.getValue();
        assertEquals("tenant-1", request.tenantId());
        assertEquals("LEAVE", request.module());
        assertEquals("LEAVE_REQUEST", request.entityType());
        assertEquals("req-1", request.entityId());
        assertEquals("emp-1", request.employeeId());
        assertEquals(0, new BigDecimal("5").compareTo(request.days()));
        assertEquals("type-1", request.leaveTypeId());
        // No facts reader wired here: department criteria simply do not match,
        // exactly like the engine's documented absent-context behaviour.
        assertNull(request.departmentId());
    }

    @Test
    void nonFinalApprovalKeepsRequestPendingAndReportsNextLevel() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(chainPort.hasChain("tenant-1", "LEAVE_REQUEST", "req-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(
                        ApprovalChainPort.Outcome.CONTINUE, 2));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", "Looks fine"));

        assertEquals("PENDING", response.request().status());
        assertTrue(response.pendingApproval());
        assertEquals(2, response.nextLevel());
        // The engine already persisted the step decision; the business status
        // must not move until the chain finishes.
        verify(requestRepository, never()).save(any(LeaveRequest.class));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));

        ArgumentCaptor<ApprovalChainPort.DecisionRequest> captor =
                ArgumentCaptor.forClass(ApprovalChainPort.DecisionRequest.class);
        verify(chainPort).decide(captor.capture());
        assertEquals("user-hr", captor.getValue().actorUserId());
        assertEquals("approve", captor.getValue().action());
        assertEquals("Looks fine", captor.getValue().note());
    }

    @Test
    void finalChainApprovalFinalisesAndMovesBalance() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type);
        LeaveBalance balance = balance(type, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(chainPort.hasChain("tenant-1", "LEAVE_REQUEST", "req-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(
                        ApprovalChainPort.Outcome.APPROVED, null));
        LeaveRequestSegment segment = new LeaveRequestSegment();
        segment.setTenantId("tenant-1");
        segment.setLeaveRequest(request);
        segment.setYear(2026);
        segment.setDays(BigDecimal.valueOf(5));
        segment.setStartDate(request.getStartDate());
        segment.setEndDate(request.getEndDate());
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1")).thenReturn(List.of(segment));
        when(balanceRepository.findForUpdate("tenant-1", "emp-1", "type-1", 2026))
                .thenReturn(Optional.of(balance));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", null));

        assertEquals("APPROVED", response.request().status());
        assertFalse(Boolean.TRUE.equals(response.pendingApproval()));
        assertNull(response.nextLevel());
        assertEquals(0, balance.getPending().intValue());
        assertEquals(5, balance.getUsed().intValue());
    }

    @Test
    void rejectionAtAnyLevelRejectsTheRequest() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type);
        LeaveBalance balance = balance(type, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(chainPort.hasChain("tenant-1", "LEAVE_REQUEST", "req-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(
                        ApprovalChainPort.Outcome.REJECTED, null));
        LeaveRequestSegment segment = new LeaveRequestSegment();
        segment.setTenantId("tenant-1");
        segment.setLeaveRequest(request);
        segment.setYear(2026);
        segment.setDays(BigDecimal.valueOf(5));
        segment.setStartDate(request.getStartDate());
        segment.setEndDate(request.getEndDate());
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1")).thenReturn(List.of(segment));
        when(balanceRepository.findForUpdate("tenant-1", "emp-1", "type-1", 2026))
                .thenReturn(Optional.of(balance));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("reject", "Staffing"));

        assertEquals("REJECTED", response.request().status());
        assertEquals(0, balance.getPending().intValue());
        assertEquals(0, balance.getUsed().intValue());
    }

    @Test
    void cancelClosesPendingChainSteps() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type);
        LeaveBalance balance = balance(type, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        LeaveRequestSegment segment = new LeaveRequestSegment();
        segment.setTenantId("tenant-1");
        segment.setLeaveRequest(request);
        segment.setYear(2026);
        segment.setDays(BigDecimal.valueOf(5));
        segment.setStartDate(request.getStartDate());
        segment.setEndDate(request.getEndDate());
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1")).thenReturn(List.of(segment));
        when(balanceRepository.findForUpdate("tenant-1", "emp-1", "type-1", 2026))
                .thenReturn(Optional.of(balance));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(employeeCtx(), "req-1",
                new LeaveRequestActionRequest("cancel", null));

        assertEquals("CANCELLED", response.request().status());
        verify(chainPort).cancel("tenant-1", "LEAVE_REQUEST", "req-1");
    }
}
