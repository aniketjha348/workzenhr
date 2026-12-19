package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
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
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort.LeaveAttendanceNotice;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort.LeaveDecisionNotice;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveRequestServiceImplTest {

    private LeaveRequestRepository requestRepository;
    private LeaveTypeRepository typeRepository;
    private LeaveBalanceRepository balanceRepository;
    private LeaveRequestSegmentRepository segmentRepository;
    private LeaveLedgerEntryRepository ledgerRepository;
    private LeaveRequestServiceImpl service;

    @BeforeEach
    void setUp() {
        requestRepository = mock(LeaveRequestRepository.class);
        typeRepository = mock(LeaveTypeRepository.class);
        balanceRepository = mock(LeaveBalanceRepository.class);
        segmentRepository = mock(LeaveRequestSegmentRepository.class);
        ledgerRepository = mock(LeaveLedgerEntryRepository.class);
        LeaveAccrualServiceImpl accrual = new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository);
        service = new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository, accrual);
        when(requestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any(LeaveLedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        // LEAVE-02: atomic status claim succeeds by default in mocked tests.
        when(requestRepository.claimDecision(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any())).thenReturn(1);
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
        t.setColorKey("emerald");
        t.setAnnualQuota(quota);
        t.setIsPaid(true);
        t.setRequiresApproval(true);
        t.setCarryForward(false);
        t.setAccrualModel("UPFRONT");
        t.setAccrualAmount(BigDecimal.ZERO);
        return t;
    }

    private LeaveBalance balance(LeaveType type, String entitled, int used, int pending) {
        LeaveBalance b = new LeaveBalance();
        b.setTenantId("tenant-1");
        b.setEmployeeId("emp-1");
        b.setLeaveType(type);
        b.setYear(2026);
        b.setEntitled(new BigDecimal(entitled));
        b.setUsed(BigDecimal.valueOf(used));
        b.setPending(BigDecimal.valueOf(pending));
        b.setCarriedForward(BigDecimal.ZERO);
        return b;
    }

    /** Next Monday..Friday (5 working days with Sunday weekly-off) relative to today, so the [-365,+730] window always passes. */
    private LocalDate[] nextMonToFri() {
        LocalDate d = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(7);
        while (d.getDayOfWeek().getValue() != 1) {
            d = d.plusDays(1);
        }
        // Keep the whole week in one leave year: a Mon-Fri range crossing
        // New Year produces two segments (hence two ledger entries), which
        // the single-segment assertions in these tests do not expect.
        if (d.getYear() != d.plusDays(4).getYear()) {
            d = d.plusDays(7);
        }
        return new LocalDate[]{d, d.plusDays(4)};
    }

    private LeaveRequest pendingRequest(LeaveType type, int days) {
        LeaveRequest r = new LeaveRequest();
        r.setId("req-1");
        r.setTenantId("tenant-1");
        r.setEmployeeId("emp-1");
        r.setLeaveType(type);
        r.setStartDate("2026-01-05");
        r.setEndDate("2026-01-09");
        r.setDays(BigDecimal.valueOf(days));
        r.setReason("Family trip");
        r.setStatus("PENDING");
        return r;
    }

    private LeaveRequestSegment segment(LeaveRequest request, int year, int days) {
        LeaveRequestSegment s = new LeaveRequestSegment();
        s.setTenantId("tenant-1");
        s.setLeaveRequest(request);
        s.setYear(year);
        s.setDays(BigDecimal.valueOf(days));
        s.setStartDate(request.getStartDate());
        s.setEndDate(request.getEndDate());
        return s;
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Test
    void createReservesPendingAndWritesRequestedLedger() {
        LeaveType type = paidType(12);
        LeaveBalance balance = balance(type, "12", 0, 0);
        LocalDate[] range = nextMonToFri();
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(eq("tenant-1"), eq("emp-1"), any(), eq(range[0].toString()), eq(range[1].toString())))
                .thenReturn(Optional.empty());
        when(balanceRepository.findForUpdate(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any()))
                .thenReturn(Optional.of(balance));

        CreateLeaveRequestResponse response = service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "  Family trip  "));

        // TS semantics: reserve on create — pending 0 -> 5, used unchanged, status PENDING.
        assertEquals(5, balance.getPending().intValue());
        assertEquals(0, balance.getUsed().intValue());
        assertEquals("PENDING", response.request().status());
        assertEquals(0, new BigDecimal("5").compareTo(response.request().days()));
        assertEquals("Family trip", response.request().reason()); // trimmed, as Zod .trim()

        ArgumentCaptor<LeaveLedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository, times(1)).save(ledgerCaptor.capture());
        LeaveLedgerEntry entry = ledgerCaptor.getValue();
        assertEquals("REQUESTED", entry.getType());
        assertEquals("PENDING", entry.getBucket());
        assertEquals(0, new BigDecimal("5").compareTo(entry.getDays()));
    }

    @Test
    void createFiresLeaveRequestedWorkflowEventAfterPersistence() {
        WorkflowTriggerPort workflowPort = mock(WorkflowTriggerPort.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<WorkflowTriggerPort> workflowProvider = mock(ObjectProvider.class);
        when(workflowProvider.getIfAvailable()).thenReturn(workflowPort);
        LeaveAccrualServiceImpl accrual = new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository);
        LeaveRequestServiceImpl wired = new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository, accrual,
                null, null, null, null, null, null, null, workflowProvider);

        LeaveType type = paidType(12);
        LeaveBalance balance = balance(type, "12", 0, 0);
        LocalDate[] range = nextMonToFri();
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(eq("tenant-1"), eq("emp-1"), any(), eq(range[0].toString()), eq(range[1].toString())))
                .thenReturn(Optional.empty());
        when(balanceRepository.findForUpdate(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any()))
                .thenReturn(Optional.of(balance));
        when(requestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> {
            LeaveRequest r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId("req-1");
            }
            return r;
        });

        wired.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "Family trip"));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(workflowPort).fire(eq("tenant-1"), eq("leave.requested"), payload.capture());
        assertEquals(true, payload.getValue().contains("\"leaveRequestId\":\"req-1\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"employeeId\":\"emp-1\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"leaveTypeId\":\"type-1\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"startDate\":\"" + range[0] + "\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"endDate\":\"" + range[1] + "\""), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"days\":5"), payload.getValue());
        assertEquals(true, payload.getValue().contains("\"halfDay\":false"), payload.getValue());
        // Fired after the REQUESTED ledger write (request+segments+reserve persisted).
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(ledgerRepository, workflowPort);
        inOrder.verify(ledgerRepository).save(any(LeaveLedgerEntry.class));
        inOrder.verify(workflowPort).fire(eq("tenant-1"), eq("leave.requested"), any());
    }

    @Test
    void createOverlappingRequestRejected() {
        LeaveType type = paidType(12);
        LocalDate[] range = nextMonToFri();
        LeaveRequest existing = pendingRequest(type, 5);
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(eq("tenant-1"), eq("emp-1"), any(), eq(range[0].toString()), eq(range[1].toString())))
                .thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), " overlapping ")));

        assertEquals("You already have a pending or approved leave request overlapping these dates.", ex.getMessage());
        verify(requestRepository, never()).save(any(LeaveRequest.class));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
    }

    @Test
    void createInsufficientBalanceRejected() {
        LeaveType type = paidType(12);
        LeaveBalance balance = balance(type, "2", 0, 0); // only 2 entitled, needs 5 working days
        LocalDate[] range = nextMonToFri();
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(balanceRepository.findForUpdate(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any()))
                .thenReturn(Optional.of(balance));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "Too long trip")));

        assertEquals("Not enough leave balance for the " + range[0].getYear() + " leave year.", ex.getMessage());
        verify(requestRepository, never()).save(any(LeaveRequest.class));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
    }

    @Test
    void createReversedDatesRejected() {
        LocalDate[] range = nextMonToFri();
        assertThrows(BusinessException.class, () -> service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[1].toString(), range[0].toString(), "Reversed range")));
    }

    // ------------------------------------------------------------------
    // Decide: approve (pending -> used, APPROVED ledger pair)
    // ------------------------------------------------------------------

    @Test
    void duplicateDecisionLosesTheAtomicClaimBeforeTouchingBalances() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(requestRepository.claimDecision(anyString(), anyString(), anyString(), anyString(),
                any(), any(), any())).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.decideLeaveRequest(approverCtx(), "req-1",
                        new LeaveRequestActionRequest("approve", "Late duplicate")));

        assertEquals(409, ex.status());
        verify(balanceRepository, never()).findForUpdate(any(), any(), any(), any());
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
    }

    @Test
    void approveMovesPendingToUsedAndWritesApprovedLedgerPair() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        LeaveBalance balance = balance(type, "12", 0, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1"))
                .thenReturn(List.of(segment(request, 2026, 5)));
        when(balanceRepository.findForUpdate(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(Optional.of(balance));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", "Enjoy"));

        assertEquals("APPROVED", response.request().status());
        assertEquals("hr@example.com", response.request().reviewerEmail());
        // The move is pending -> used (TS); available is unchanged by approval
        // because create already reserved the days as pending.
        assertEquals(0, balance.getPending().intValue());
        assertEquals(5, balance.getUsed().intValue());

        ArgumentCaptor<LeaveBalance> balanceCaptor = ArgumentCaptor.forClass(LeaveBalance.class);
        verify(balanceRepository, times(1)).save(balanceCaptor.capture());
        assertEquals(5, balanceCaptor.getValue().getUsed().intValue());

        ArgumentCaptor<LeaveLedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository, times(2)).save(ledgerCaptor.capture());
        List<LeaveLedgerEntry> entries = ledgerCaptor.getAllValues();
        assertEquals("PENDING", entries.get(0).getBucket());
        assertEquals("APPROVED", entries.get(0).getType());
        assertEquals(0, new BigDecimal("-5").compareTo(entries.get(0).getDays()));
        assertEquals(0, new BigDecimal("0").compareTo(entries.get(0).getBalanceAfter()));
        assertEquals("USED", entries.get(1).getBucket());
        assertEquals("APPROVED", entries.get(1).getType());
        assertEquals(0, new BigDecimal("5").compareTo(entries.get(1).getDays())); // the debit against used
        assertEquals(0, new BigDecimal("5").compareTo(entries.get(1).getBalanceAfter()));
    }

    @Test
    void rejectReleasesPendingAndWritesRejectedLedger() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        LeaveBalance balance = balance(type, "12", 0, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1"))
                .thenReturn(List.of(segment(request, 2026, 5)));
        when(balanceRepository.findForUpdate(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(Optional.of(balance));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("reject", "Staffing"));

        assertEquals("REJECTED", response.request().status());
        assertEquals(0, balance.getPending().intValue());
        assertEquals(0, balance.getUsed().intValue());

        ArgumentCaptor<LeaveLedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository, times(1)).save(ledgerCaptor.capture());
        LeaveLedgerEntry entry = ledgerCaptor.getValue();
        assertEquals("REJECTED", entry.getType());
        assertEquals("PENDING", entry.getBucket());
        assertEquals(0, new BigDecimal("-5").compareTo(entry.getDays()));
        assertEquals(0, new BigDecimal("0").compareTo(entry.getBalanceAfter()));
    }

    @Test
    void cancelByRequesterReleasesPending() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        LeaveBalance balance = balance(type, "12", 0, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1"))
                .thenReturn(List.of(segment(request, 2026, 5)));
        when(balanceRepository.findForUpdate(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(Optional.of(balance));

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(employeeCtx(), "req-1",
                new LeaveRequestActionRequest("cancel", null));

        assertEquals("CANCELLED", response.request().status());
        assertEquals(0, balance.getPending().intValue());
        ArgumentCaptor<LeaveLedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository, times(1)).save(ledgerCaptor.capture());
        assertEquals("CANCELLED", ledgerCaptor.getValue().getType());
    }

    @Test
    void cancelByNonRequesterRejected() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));

        assertThrows(BusinessException.class, () -> service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("cancel", null)));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
    }

    @Test
    void selfApprovalRejected() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));

        // Approver ctx re-pointed at the requester (emp-1) with HR role + permission.
        LeaveActorContext selfHr = new LeaveActorContext("tenant-1", "emp@example.com", "HR_ADMIN", "user-1", "emp-1",
                List.of("leave:approve"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.decideLeaveRequest(selfHr, "req-1",
                new LeaveRequestActionRequest("approve", null)));
        assertEquals("You cannot approve or reject your own leave request.", ex.getMessage());
    }

    // ------------------------------------------------------------------
    // Decision notifications (foundation port)
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private LeaveRequestServiceImpl serviceWithPort(LeaveDecisionNotificationPort port) {
        ObjectProvider<LeaveDecisionNotificationPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);
        return new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository,
                new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository),
                provider);
    }

    private void stubPendingApproveScenario() {
        LeaveType type = paidType(12);
        LeaveRequest request = pendingRequest(type, 5);
        LeaveBalance balance = balance(type, "12", 0, 5);
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(request));
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-1"))
                .thenReturn(List.of(segment(request, 2026, 5)));
        when(balanceRepository.findForUpdate(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(Optional.of(balance));
    }

    @Test
    void approveInvokesDecisionNotificationPortOnceWithNotice() {
        LeaveDecisionNotificationPort port = mock(LeaveDecisionNotificationPort.class);
        LeaveRequestServiceImpl notifying = serviceWithPort(port);
        stubPendingApproveScenario();

        notifying.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", "Enjoy"));

        ArgumentCaptor<LeaveDecisionNotice> captor = ArgumentCaptor.forClass(LeaveDecisionNotice.class);
        verify(port, times(1)).notifyLeaveDecision(captor.capture());
        LeaveDecisionNotice notice = captor.getValue();
        assertEquals("tenant-1", notice.tenantId());
        assertEquals("emp-1", notice.employeeId());
        assertEquals("req-1", notice.leaveRequestId());
        assertEquals("APPROVED", notice.status());
        assertEquals("2026-01-05", notice.startDate());
        assertEquals("2026-01-09", notice.endDate());
        assertEquals(5, notice.days());
        assertEquals("Enjoy", notice.note());
    }

    @Test
    void rejectInvokesDecisionNotificationPortOnceWithRejectedStatus() {
        LeaveDecisionNotificationPort port = mock(LeaveDecisionNotificationPort.class);
        LeaveRequestServiceImpl notifying = serviceWithPort(port);
        stubPendingApproveScenario();

        notifying.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("reject", "Staffing"));

        ArgumentCaptor<LeaveDecisionNotice> captor = ArgumentCaptor.forClass(LeaveDecisionNotice.class);
        verify(port, times(1)).notifyLeaveDecision(captor.capture());
        assertEquals("REJECTED", captor.getValue().status());
        assertEquals("tenant-1", captor.getValue().tenantId());
        assertEquals("emp-1", captor.getValue().employeeId());
    }

    @Test
    void approveWithoutRegisteredPortStillSucceeds() {
        @SuppressWarnings("unchecked")
        ObjectProvider<LeaveDecisionNotificationPort> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);
        LeaveRequestServiceImpl noPort = new LeaveRequestServiceImpl(requestRepository, typeRepository,
                balanceRepository, segmentRepository, ledgerRepository,
                new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository),
                emptyProvider);
        stubPendingApproveScenario();

        LeaveRequestDecisionResponse response = noPort.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", null));

        assertEquals("APPROVED", response.request().status());
    }

    @Test
    void nullNotifierConstructionStillSucceeds() {
        // The plain 6-arg constructor (used above) carries no provider at all.
        stubPendingApproveScenario();

        LeaveRequestDecisionResponse response = service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", null));

        assertEquals("APPROVED", response.request().status());
    }

    // ------------------------------------------------------------------
    // Attendance marking on approval (foundation port)
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private LeaveRequestServiceImpl serviceWithAttendancePort(LeaveAttendanceMarkingPort port) {
        ObjectProvider<LeaveAttendanceMarkingPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);
        return new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository,
                new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository),
                null, provider);
    }

    @Test
    void approveMarksAttendanceOnceWithEmployeeAndDateRange() {
        LeaveAttendanceMarkingPort port = mock(LeaveAttendanceMarkingPort.class);
        LeaveRequestServiceImpl marking = serviceWithAttendancePort(port);
        stubPendingApproveScenario();

        marking.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", "Enjoy"));

        ArgumentCaptor<LeaveAttendanceNotice> captor = ArgumentCaptor.forClass(LeaveAttendanceNotice.class);
        verify(port, times(1)).markApprovedLeave(captor.capture());
        LeaveAttendanceNotice notice = captor.getValue();
        assertEquals("tenant-1", notice.tenantId());
        assertEquals("emp-1", notice.employeeId());
        assertEquals("2026-01-05", notice.startDate());
        assertEquals("2026-01-09", notice.endDate());
        assertEquals("type-1", notice.leaveTypeId());
    }

    @Test
    void rejectDoesNotMarkAttendance() {
        LeaveAttendanceMarkingPort port = mock(LeaveAttendanceMarkingPort.class);
        LeaveRequestServiceImpl marking = serviceWithAttendancePort(port);
        stubPendingApproveScenario();

        marking.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("reject", "Staffing"));

        verify(port, never()).markApprovedLeave(any(LeaveAttendanceNotice.class));
    }

    @Test
    void cancelDoesNotMarkAttendance() {
        LeaveAttendanceMarkingPort port = mock(LeaveAttendanceMarkingPort.class);
        LeaveRequestServiceImpl marking = serviceWithAttendancePort(port);
        stubPendingApproveScenario();

        marking.decideLeaveRequest(employeeCtx(), "req-1",
                new LeaveRequestActionRequest("cancel", null));

        verify(port, never()).markApprovedLeave(any(LeaveAttendanceNotice.class));
    }

    @Test
    void approveWithoutRegisteredAttendancePortStillSucceeds() {
        @SuppressWarnings("unchecked")
        ObjectProvider<LeaveAttendanceMarkingPort> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);
        LeaveRequestServiceImpl noPort = new LeaveRequestServiceImpl(requestRepository, typeRepository,
                balanceRepository, segmentRepository, ledgerRepository,
                new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository),
                null, emptyProvider);
        stubPendingApproveScenario();

        LeaveRequestDecisionResponse response = noPort.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", null));

        assertEquals("APPROVED", response.request().status());
    }

    @Test
    void throwingAttendancePortDoesNotBreakApproval() {
        LeaveAttendanceMarkingPort port = mock(LeaveAttendanceMarkingPort.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("attendance down"))
                .when(port).markApprovedLeave(any(LeaveAttendanceNotice.class));
        LeaveRequestServiceImpl marking = serviceWithAttendancePort(port);
        stubPendingApproveScenario();

        LeaveRequestDecisionResponse response = marking.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", null));

        assertEquals("APPROVED", response.request().status());
    }

    @Test
    void decideNonPendingRejected() {
        LeaveType type = paidType(12);
        LeaveRequest decided = pendingRequest(type, 5);
        decided.setStatus("APPROVED");
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(decided));

        assertThrows(BusinessException.class, () -> service.decideLeaveRequest(approverCtx(), "req-1",
                new LeaveRequestActionRequest("approve", null)));
    }

    // ---------------------------------------------------------------- team scope

    private LeaveRequestServiceImpl serviceWithDirectory(EmployeeDirectoryPort directory) {
        LeaveAccrualServiceImpl accrual = new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository);
        return new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository, accrual, null, null, new org.springframework.beans.factory.support.StaticListableBeanFactory() {{
                    addBean("directory", directory);
                }}.getBeanProvider(EmployeeDirectoryPort.class));
    }

    @Test
    void teamScopeListsCallerPlusDirectReports() {
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        when(directory.directReportIds("tenant-1", "emp-hr")).thenReturn(List.of("emp-2", "emp-3"));
        LeaveRequestServiceImpl teamService = serviceWithDirectory(directory);
        when(requestRepository.findByTenantIdAndEmployeeIdInOrderByCreatedAtDesc(
                eq("tenant-1"), any(), any())).thenReturn(org.springframework.data.domain.Page.empty());

        teamService.listLeaveRequests(approverCtx(), null,
                new LeaveRequestListQuery("team", null, 1, 15));

        org.mockito.ArgumentCaptor<Collection<String>> ids = org.mockito.ArgumentCaptor.forClass(Collection.class);
        verify(requestRepository).findByTenantIdAndEmployeeIdInOrderByCreatedAtDesc(
                eq("tenant-1"), ids.capture(), any());
        assertEquals(java.util.Set.of("emp-hr", "emp-2", "emp-3"), new java.util.HashSet<>(ids.getValue()));
    }

    @Test
    void teamScopeWithoutDirectoryDegradesToCallerOnly() {
        when(requestRepository.findByTenantIdAndEmployeeIdInOrderByCreatedAtDesc(
                eq("tenant-1"), any(), any())).thenReturn(org.springframework.data.domain.Page.empty());

        service.listLeaveRequests(approverCtx(), null, new LeaveRequestListQuery("team", null, 1, 15));

        org.mockito.ArgumentCaptor<Collection<String>> ids = org.mockito.ArgumentCaptor.forClass(Collection.class);
        verify(requestRepository).findByTenantIdAndEmployeeIdInOrderByCreatedAtDesc(
                eq("tenant-1"), ids.capture(), any());
        assertEquals(java.util.Set.of("emp-hr"), new java.util.HashSet<>(ids.getValue()));
    }

    @Test
    void listLeaveRequestsEnrichesEmployeeNameAndCodeFromProfilePort() {
        LeaveRequest pending = new LeaveRequest();
        pending.setId("lr-1");
        pending.setTenantId("tenant-1");
        pending.setEmployeeId("emp-1");
        pending.setLeaveType(paidType(12));
        pending.setStartDate("2026-02-02");
        pending.setEndDate("2026-02-02");
        pending.setDays(new java.math.BigDecimal("1"));
        pending.setStatus("PENDING");
        when(requestRepository.findByTenantIdOrderByCreatedAtDesc(eq("tenant-1"), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(pending)));
        com.workzenhr.platform.tenant.EmployeeProfilePort profiles =
                mock(com.workzenhr.platform.tenant.EmployeeProfilePort.class);
        when(profiles.profilesById(eq("tenant-1"), any())).thenReturn(java.util.Map.of("emp-1",
                new com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile(
                        "emp-1", "Asha Rao", "E-101", null, null, null, null, null, null, null, "ACTIVE")));
        service.setEmployeeProfilePort(profiles);

        LeaveRequestDTO row = service.listLeaveRequests(approverCtx(), null,
                new LeaveRequestListQuery("all", null, 1, 15)).rows().get(0);

        assertEquals("Asha Rao", row.employeeName());
        assertEquals("E-101", row.employeeCode());
    }

    @Test
    void teamScopeStillRequiresReadAllPermission() {
        LeaveActorContext plain = employeeCtx();
        assertThrows(BusinessException.class,
                () -> service.listLeaveRequests(plain, null, new LeaveRequestListQuery("team", null, 1, 15)));
    }

    @Test
    void allScopeWithEmployeeIdNarrowsToThatEmployee() {
        when(requestRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("emp-7"), any()))
                .thenReturn(org.springframework.data.domain.Page.empty());

        service.listLeaveRequests(approverCtx(), null,
                new LeaveRequestListQuery("all", null, 1, 15, " emp-7 "));

        verify(requestRepository).findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("emp-7"), any());
        verify(requestRepository, never()).findByTenantIdOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void allScopeEmployeeFilterStillRequiresReadAllPermission() {
        LeaveActorContext plain = employeeCtx();
        assertThrows(BusinessException.class,
                () -> service.listLeaveRequests(plain, null,
                        new LeaveRequestListQuery("all", null, 1, 15, "emp-7")));
    }
}
