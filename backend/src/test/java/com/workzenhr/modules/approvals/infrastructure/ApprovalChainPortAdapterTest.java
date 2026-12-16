package com.workzenhr.modules.approvals.infrastructure;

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

import com.workzenhr.modules.approvals.application.ApprovalChainService;
import com.workzenhr.modules.approvals.application.ApprovalDecisionAction;
import com.workzenhr.modules.approvals.application.RecordStepDecisionInput;
import com.workzenhr.modules.approvals.application.RecordStepDecisionResult;
import com.workzenhr.modules.approvals.application.StartChainInput;
import com.workzenhr.modules.approvals.application.StartChainResult;
import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Translation layer between request modules and the approvals engine. */
class ApprovalChainPortAdapterTest {

    private ApprovalChainService service;
    private ApprovalStepRepository stepRepository;
    private ApprovalChainPortAdapter adapter;

    @BeforeEach
    void setUp() {
        service = mock(ApprovalChainService.class);
        stepRepository = mock(ApprovalStepRepository.class);
        adapter = new ApprovalChainPortAdapter(service, stepRepository);
    }

    private ApprovalStep step(String id, int level, ApprovalStepStatus status) {
        ApprovalStep step = new ApprovalStep();
        step.setId(id);
        step.setTenantId("tenant-1");
        step.setEntityType("LEAVE_REQUEST");
        step.setEntityId("req-1");
        step.setLevel(level);
        step.setStatus(status);
        return step;
    }

    @Test
    void startMapsFactsIntoEngineContextAndReportsCurrentLevel() {
        ApprovalStep current = step("step-1", 1, ApprovalStepStatus.PENDING);
        when(service.startApprovalChain(any(StartChainInput.class)))
                .thenReturn(new StartChainResult(true, "wf-1", List.of(current)));
        when(service.currentStep(any())).thenReturn(current);

        ApprovalChainPort.StartResult result = adapter.start(new ApprovalChainPort.StartRequest(
                "tenant-1", "LEAVE", "LEAVE_REQUEST", "req-1", "emp-1",
                new BigDecimal("3"), "type-1", "dept-1"));

        assertTrue(result.started());
        assertEquals(1, result.currentLevel());
        ArgumentCaptor<StartChainInput> captor = ArgumentCaptor.forClass(StartChainInput.class);
        verify(service).startApprovalChain(captor.capture());
        StartChainInput input = captor.getValue();
        assertEquals("tenant-1", input.tenantId());
        assertEquals("LEAVE_REQUEST", input.entityType());
        assertEquals("req-1", input.entityId());
        assertEquals("emp-1", input.employeeId());
        assertEquals(0, new BigDecimal("3").compareTo(input.context().days()));
        assertEquals("type-1", input.context().leaveTypeId());
        assertEquals("dept-1", input.context().departmentId());
    }

    @Test
    void startWithoutActiveWorkflowIsANoOp() {
        when(service.startApprovalChain(any(StartChainInput.class)))
                .thenReturn(new StartChainResult(false, null, List.of()));

        ApprovalChainPort.StartResult result = adapter.start(new ApprovalChainPort.StartRequest(
                "tenant-1", "LEAVE", "LEAVE_REQUEST", "req-1", "emp-1",
                BigDecimal.ONE, "type-1", null));

        assertFalse(result.started());
        assertNull(result.currentLevel());
    }

    @Test
    void unknownModuleKeyIsTreatedAsNoWorkflow() {
        ApprovalChainPort.StartResult result = adapter.start(new ApprovalChainPort.StartRequest(
                "tenant-1", "NOT_A_MODULE", "LEAVE_REQUEST", "req-1", "emp-1",
                BigDecimal.ONE, null, null));

        assertFalse(result.started());
        verify(service, never()).startApprovalChain(any());
    }

    @Test
    void decideRecordsOnTheCurrentStepAndMapsContinue() {
        ApprovalStep current = step("step-1", 1, ApprovalStepStatus.PENDING);
        ApprovalStep next = step("step-2", 2, ApprovalStepStatus.PENDING);
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-1", "LEAVE_REQUEST", "req-1")).thenReturn(List.of(current, next));
        when(service.currentStep(any())).thenReturn(current);
        when(service.recordStepDecision(any(RecordStepDecisionInput.class)))
                .thenReturn(new RecordStepDecisionResult(
                        com.workzenhr.modules.approvals.application.ChainOutcome.CONTINUE, next));

        ApprovalChainPort.DecisionResult result = adapter.decide(new ApprovalChainPort.DecisionRequest(
                "tenant-1", "LEAVE_REQUEST", "req-1", "user-hr", "hr@example.com", "HR_ADMIN",
                "reject", "noted"));

        assertEquals(ApprovalChainPort.Outcome.CONTINUE, result.outcome());
        assertEquals(2, result.nextLevel());
        ArgumentCaptor<RecordStepDecisionInput> captor =
                ArgumentCaptor.forClass(RecordStepDecisionInput.class);
        verify(service).recordStepDecision(captor.capture());
        assertEquals("step-1", captor.getValue().stepId());
        assertEquals(ApprovalDecisionAction.REJECT, captor.getValue().action());
        assertEquals("hr@example.com", captor.getValue().actorEmail());
        assertEquals("noted", captor.getValue().note());
    }

    @Test
    void decideWithoutStepsReportsNone() {
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-1", "LEAVE_REQUEST", "req-1")).thenReturn(List.of());

        ApprovalChainPort.DecisionResult result = adapter.decide(new ApprovalChainPort.DecisionRequest(
                "tenant-1", "LEAVE_REQUEST", "req-1", "user-hr", "hr@example.com", "HR_ADMIN",
                "approve", null));

        assertEquals(ApprovalChainPort.Outcome.NONE, result.outcome());
        verify(service, never()).recordStepDecision(any());
    }

    @Test
    void hasChainReflectsMaterialisedSteps() {
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-1", "LEAVE_REQUEST", "req-1"))
                .thenReturn(List.of(step("step-1", 1, ApprovalStepStatus.PENDING)));
        assertTrue(adapter.hasChain("tenant-1", "LEAVE_REQUEST", "req-1"));

        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-1", "LEAVE_REQUEST", "req-2")).thenReturn(List.of());
        assertFalse(adapter.hasChain("tenant-1", "LEAVE_REQUEST", "req-2"));
    }

    @Test
    void cancelSkipsOnlyPendingSteps() {
        ApprovalStep pending = step("step-2", 2, ApprovalStepStatus.PENDING);
        ApprovalStep approved = step("step-1", 1, ApprovalStepStatus.APPROVED);
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                eq("tenant-1"), eq("LEAVE_REQUEST"), eq("req-1")))
                .thenReturn(List.of(approved, pending));

        adapter.cancel("tenant-1", "LEAVE_REQUEST", "req-1");

        assertEquals(ApprovalStepStatus.APPROVED, approved.getStatus());
        assertEquals(ApprovalStepStatus.SKIPPED, pending.getStatus());
        verify(stepRepository).save(pending);
        verify(stepRepository, never()).save(approved);
    }
}
