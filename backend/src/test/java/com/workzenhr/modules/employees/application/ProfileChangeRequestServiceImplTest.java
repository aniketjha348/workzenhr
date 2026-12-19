package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.modules.employees.domain.EmployeeHistory;
import com.workzenhr.modules.employees.domain.EmployeeProfileChangeRequest;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeHistoryRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeProfileChangeRequestRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link ProfileChangeRequestServiceImpl} (issue #108). */
class ProfileChangeRequestServiceImplTest {

    private EmployeeRepository employeeRepository;
    private EmployeeProfileChangeRequestRepository changeRequestRepository;
    private EmployeeHistoryRepository historyRepository;
    private EmployeeEventRepository eventRepository;
    private ObjectProvider<ApprovalChainPort> approvalChainProvider;
    private ApprovalChainPort approvalChainPort;
    private ProfileChangeRequestServiceImpl service;
    private Employee employee;

    private static final EmployeeActorContext ESS_CTX = new EmployeeActorContext(
            "tenant-1", "asha@example.com", "EMPLOYEE", "user-1", "emp-1", List.of("ess:access"));

    private static final EmployeeActorContext HR_CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-2", "emp-hr", List.of("employees:read", "employees:write"));

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        changeRequestRepository = mock(EmployeeProfileChangeRequestRepository.class);
        historyRepository = mock(EmployeeHistoryRepository.class);
        eventRepository = mock(EmployeeEventRepository.class);
        approvalChainProvider = mock(ObjectProvider.class);
        approvalChainPort = mock(ApprovalChainPort.class);
        when(approvalChainProvider.getIfAvailable()).thenReturn(approvalChainPort);
        service = new ProfileChangeRequestServiceImpl(employeeRepository, changeRequestRepository,
                historyRepository, eventRepository, approvalChainProvider);

        employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setFirstName("Asha");
        employee.setLastName("Rao");
        employee.setPhone("9876543210");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(changeRequestRepository.save(any(EmployeeProfileChangeRequest.class))).thenAnswer(invocation -> {
            EmployeeProfileChangeRequest row = invocation.getArgument(0);
            if (row.getId() == null) {
                row.setId("pcr-1");
            }
            return row;
        });
        when(approvalChainPort.start(any())).thenReturn(new ApprovalChainPort.StartResult(false, null, null));
    }

    // ---------------------------------------------------------------- create

    @Test
    void createOwnRejectsAFieldOutsideTheSelfServiceWhitelist() {
        Map<String, String> changes = new LinkedHashMap<>();
        changes.put("salaryMonthly", "999999");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createOwn(ESS_CTX, new ProfileChangeRequestCreate(changes, null)));

        assertTrue(ex.getMessage().contains("cannot be changed through self-service"), ex.getMessage());
        verify(changeRequestRepository, never()).save(any());
    }

    @Test
    void createOwnPersistsPendingAndStartsTheApprovalChain() {
        Map<String, String> changes = new LinkedHashMap<>();
        changes.put("phone", "9123456780");
        changes.put("address", "12 MG Road");

        ProfileChangeRequestDTO dto = service.createOwn(ESS_CTX,
                new ProfileChangeRequestCreate(changes, "Moved house"));

        assertEquals("PENDING", dto.status());
        assertEquals("9123456780", dto.changes().get("phone"));
        assertEquals("Asha Rao", dto.employeeName());
        ArgumentCaptor<ApprovalChainPort.StartRequest> start =
                ArgumentCaptor.forClass(ApprovalChainPort.StartRequest.class);
        verify(approvalChainPort).start(start.capture());
        assertEquals("EMPLOYEE_PROFILE", start.getValue().module());
        assertEquals("EMPLOYEE_PROFILE_CHANGE_REQUEST", start.getValue().entityType());
        assertEquals("pcr-1", start.getValue().entityId());
        assertEquals("emp-1", start.getValue().employeeId());
    }

    @Test
    void createOwnRejectsValuesIdenticalToTheCurrentProfile() {
        Map<String, String> changes = Map.of("phone", "9876543210");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createOwn(ESS_CTX, new ProfileChangeRequestCreate(changes, null)));

        assertTrue(ex.getMessage().contains("match the current profile"), ex.getMessage());
    }

    @Test
    void createOwnRequiresAnEmployeeProfile() {
        EmployeeActorContext noEmployee = new EmployeeActorContext(
                "tenant-1", "asha@example.com", "EMPLOYEE", "user-1", null, List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createOwn(noEmployee, new ProfileChangeRequestCreate(Map.of("phone", "1"), null)));

        assertTrue(ex.getMessage().contains("employee profile"), ex.getMessage());
    }

    // ---------------------------------------------------------------- decide

    @Test
    void approveWithoutAConfiguredChainAppliesTheChangesAndWritesHistory() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\",\"city\":\"Pune\"}");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));
        when(approvalChainPort.hasChain("tenant-1", "EMPLOYEE_PROFILE_CHANGE_REQUEST", "pcr-1"))
                .thenReturn(false);

        ProfileChangeRequestDTO dto = service.decide(HR_CTX, "emp-1", "pcr-1",
                new ProfileChangeDecisionRequest("approve", "Verified"));

        assertEquals("APPROVED", dto.status());
        assertEquals("9123456780", employee.getPhone());
        assertEquals("Pune", employee.getCity());
        ArgumentCaptor<EmployeeHistory> history = ArgumentCaptor.forClass(EmployeeHistory.class);
        verify(historyRepository, org.mockito.Mockito.times(2)).save(history.capture());
        assertEquals(List.of("phone", "city"),
                history.getAllValues().stream().map(EmployeeHistory::getFieldName).toList());
        ArgumentCaptor<EmployeeEvent> event = ArgumentCaptor.forClass(EmployeeEvent.class);
        verify(eventRepository).save(event.capture());
        assertEquals("PROFILE_CHANGE", event.getValue().getType());
    }

    @Test
    void rejectWithoutAConfiguredChainLeavesTheEmployeeUntouched() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));
        when(approvalChainPort.hasChain("tenant-1", "EMPLOYEE_PROFILE_CHANGE_REQUEST", "pcr-1"))
                .thenReturn(false);

        ProfileChangeRequestDTO dto = service.decide(HR_CTX, "emp-1", "pcr-1",
                new ProfileChangeDecisionRequest("reject", "Call HR first"));

        assertEquals("REJECTED", dto.status());
        assertEquals("9876543210", employee.getPhone());
        verify(historyRepository, never()).save(any());
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void intermediateChainApprovalKeepsTheRequestPendingAndDoesNotApply() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));
        when(approvalChainPort.hasChain("tenant-1", "EMPLOYEE_PROFILE_CHANGE_REQUEST", "pcr-1"))
                .thenReturn(true);
        when(approvalChainPort.decide(any()))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.CONTINUE, 2));

        ProfileChangeRequestDTO dto = service.decide(HR_CTX, "emp-1", "pcr-1",
                new ProfileChangeDecisionRequest("approve", null));

        assertEquals("PENDING", dto.status());
        assertEquals("9876543210", employee.getPhone());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void finalChainRejectionMarksTheRequestRejected() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));
        when(approvalChainPort.hasChain("tenant-1", "EMPLOYEE_PROFILE_CHANGE_REQUEST", "pcr-1"))
                .thenReturn(true);
        when(approvalChainPort.decide(any()))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.REJECTED, null));

        ProfileChangeRequestDTO dto = service.decide(HR_CTX, "emp-1", "pcr-1",
                new ProfileChangeDecisionRequest("approve", null));

        // The engine's REJECTED answer wins over the requested action.
        assertEquals("REJECTED", dto.status());
        assertEquals("9876543210", employee.getPhone());
    }

    @Test
    void decideRejectsSelfDecision() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        row.setRequestedByUserId("user-2");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.decide(HR_CTX, "emp-1", "pcr-1",
                        new ProfileChangeDecisionRequest("approve", null)));

        assertTrue(ex.getMessage().contains("your own"), ex.getMessage());
    }

    @Test
    void decideRejectsAnAlreadyDecidedRequest() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        row.setStatus("APPROVED");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.decide(HR_CTX, "emp-1", "pcr-1",
                        new ProfileChangeDecisionRequest("approve", null)));

        assertTrue(ex.getMessage().contains("already been decided"), ex.getMessage());
    }

    // ---------------------------------------------------------------- cancel

    @Test
    void cancelOwnMarksTheRequestCancelledAndCancelsTheChain() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));

        ProfileChangeRequestDTO dto = service.cancelOwn(ESS_CTX, "pcr-1");

        assertEquals("CANCELLED", dto.status());
        verify(approvalChainPort).cancel("tenant-1", "EMPLOYEE_PROFILE_CHANGE_REQUEST", "pcr-1");
    }

    @Test
    void cancelOwnRejectsAnAlreadyDecidedRequest() {
        EmployeeProfileChangeRequest row = pendingRow("{\"phone\":\"9123456780\"}");
        row.setStatus("REJECTED");
        when(changeRequestRepository.findByIdAndTenantIdAndEmployeeId("pcr-1", "tenant-1", "emp-1"))
                .thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.cancelOwn(ESS_CTX, "pcr-1"));

        assertTrue(ex.getMessage().contains("pending"), ex.getMessage());
        assertNull(row.getDecidedAt());
    }

    private EmployeeProfileChangeRequest pendingRow(String changesJson) {
        EmployeeProfileChangeRequest row = new EmployeeProfileChangeRequest();
        row.setId("pcr-1");
        row.setTenantId("tenant-1");
        row.setEmployeeId("emp-1");
        row.setRequestedByUserId("user-1");
        row.setRequestedByEmail("asha@example.com");
        row.setChangesJson(changesJson);
        row.setStatus("PENDING");
        return row;
    }
}
