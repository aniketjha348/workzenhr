package com.workzenhr.modules.notifications.workflow.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowExecutionRepository;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowRuleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

class WorkflowRuleServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String ACTIONS =
            "[{\"type\":\"EMAIL\",\"to\":\"hr@example.com\",\"subject\":\"Hi\"}]";

    private WorkflowRuleRepository ruleRepository;
    private WorkflowExecutionRepository executionRepository;
    private WorkflowRuleServiceImpl service;

    @BeforeEach
    void setUp() {
        ruleRepository = mock(WorkflowRuleRepository.class);
        executionRepository = mock(WorkflowExecutionRepository.class);
        service = new WorkflowRuleServiceImpl(ruleRepository, executionRepository, new ObjectMapper());
        when(ruleRepository.save(any(WorkflowRule.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static WorkflowRule rule(String id, String tenantId) {
        WorkflowRule rule = new WorkflowRule(tenantId, "Rule " + id, "leave.decided",
                null, ACTIONS, true, "user-1");
        rule.setId(id);
        return rule;
    }

    private static UpsertWorkflowRuleRequest request(String conditionsJson, String actionsJson) {
        return new UpsertWorkflowRuleRequest("Leave alerts", "leave.decided",
                conditionsJson, actionsJson, null);
    }

    // ------------------------------------------------------------------ create

    @Test
    void createDefaultsToEnabledAndTrimsStoredConditions() {
        WorkflowRuleView view = service.createRule(TENANT, "user-1",
                request("  {\"status\":\"APPROVED\"}  ", ACTIONS));

        assertTrue(view.enabled());
        assertEquals("{\"status\":\"APPROVED\"}", view.conditionsJson());
        assertEquals("leave.decided", view.eventType());
        ArgumentCaptor<WorkflowRule> captor = ArgumentCaptor.forClass(WorkflowRule.class);
        verify(ruleRepository).save(captor.capture());
        assertEquals(TENANT, captor.getValue().getTenantId());
        assertEquals("user-1", captor.getValue().getCreatedBy());
    }

    @Test
    void createHonoursExplicitDisabledFlagAndNullConditions() {
        WorkflowRuleView view = service.createRule(TENANT, "user-1",
                new UpsertWorkflowRuleRequest("Quiet", "payroll.run.paid", null, ACTIONS, false));

        assertFalse(view.enabled());
        assertEquals(null, view.conditionsJson());
    }

    @Test
    void createRejectsMalformedEventConditionsAndActions() {
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, "user-1",
                new UpsertWorkflowRuleRequest("x", "leave decided", null, ACTIONS, null)));
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, "user-1",
                request("[{\"field\":\"status\",\"op\":\"contains\",\"value\":\"A\"}]", ACTIONS)));
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, "user-1",
                request("{broken", ACTIONS)));
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, "user-1",
                request(null, "{broken")));
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, "user-1",
                request(null, "{\"type\":\"EMAIL\"}")));
        verify(ruleRepository, never()).save(any(WorkflowRule.class));
    }

    @Test
    void createRejectsUnknownActionTypeAndEmptyActions() {
        BusinessException unknown = assertThrows(BusinessException.class, () -> service.createRule(
                TENANT, "user-1", request(null, "[{\"type\":\"FAX\",\"to\":\"1\"}]")));
        assertEquals(ErrorCodes.VALIDATION_FAILED, unknown.errorCode());
        assertEquals(400, unknown.status());
        assertThrows(BusinessException.class, () -> service.createRule(
                TENANT, "user-1", request(null, "[]")));
        assertThrows(BusinessException.class, () -> service.createRule(
                TENANT, "user-1", request(null, "[{\"to\":\"a@b.c\"}]")));
        verify(ruleRepository, never()).save(any(WorkflowRule.class));
    }

    @Test
    void createRequiresNameAndCreator() {
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, "user-1",
                new UpsertWorkflowRuleRequest(" ", "leave.decided", null, ACTIONS, null)));
        assertThrows(BusinessException.class, () -> service.createRule(TENANT, " ",
                request(null, ACTIONS)));
        verify(ruleRepository, never()).save(any(WorkflowRule.class));
    }

    // ------------------------------------------------------------------ update

    @Test
    void updateForeignRuleIsNotFound() {
        when(ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull("r-other", TENANT))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateRule(TENANT, "r-other", request(null, ACTIONS)));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
        verify(ruleRepository, never()).save(any(WorkflowRule.class));
    }

    @Test
    void updateKeepsEnabledWhenNullAndClearsConditionsWhenNull() {
        WorkflowRule existing = rule("r1", TENANT);
        existing.setEnabled(false);
        existing.setConditionsJson("{\"status\":\"APPROVED\"}");
        when(ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull("r1", TENANT))
                .thenReturn(Optional.of(existing));

        WorkflowRuleView view = service.updateRule(TENANT, "r1", request(null, ACTIONS));

        assertFalse(view.enabled(), "null enabled must keep the current value");
        assertEquals(null, view.conditionsJson(), "null conditions clear to match-all");
        assertEquals("Leave alerts", existing.getName());
    }

    // --------------------------------------------------------- enable / delete

    @Test
    void setEnabledIsIdempotentAndPersistsOnce() {
        WorkflowRule existing = rule("r1", TENANT);
        when(ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull("r1", TENANT))
                .thenReturn(Optional.of(existing));

        assertFalse(service.setEnabled(TENANT, "r1", false).enabled());
        assertFalse(service.setEnabled(TENANT, "r1", false).enabled());

        verify(ruleRepository, org.mockito.Mockito.times(1)).save(existing);
    }

    @Test
    void softDeleteDisablesAndStampsDeletedAt() {
        WorkflowRule existing = rule("r1", TENANT);
        when(ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull("r1", TENANT))
                .thenReturn(Optional.of(existing));

        WorkflowRuleView view = service.deleteRule(TENANT, "r1");

        assertFalse(view.enabled());
        assertNotNull(existing.getDeletedAt());
        verify(ruleRepository).save(existing);
    }

    @Test
    void deleteOfAlreadyDeletedRuleIsNotFound() {
        when(ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull("r1", TENANT))
                .thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> service.deleteRule(TENANT, "r1"));
        verify(ruleRepository, never()).save(any(WorkflowRule.class));
    }

    // -------------------------------------------------------------------- list

    @Test
    void listRulesNeverSurfacesForeignOrDeletedRows() {
        WorkflowRule deleted = rule("r-del", TENANT);
        deleted.setDeletedAt(Instant.now());
        when(ruleRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT))
                .thenReturn(List.of(rule("r1", TENANT), rule("r-foreign", "tenant-2"), deleted));

        List<WorkflowRuleView> views = service.listRules(TENANT);

        assertEquals(1, views.size());
        assertEquals("r1", views.get(0).id());
    }

    @Test
    void listExecutionsBoundsLimitAndMapsStatus() {
        WorkflowExecution row = new WorkflowExecution(TENANT, "r1", "leave.decided", "{}",
                WorkflowExecutionStatus.PARTIAL_FAILURE, "{\"detail\":1}");
        row.setId("x1");
        WorkflowExecution foreign = new WorkflowExecution("tenant-2", "r1", "leave.decided", "{}",
                WorkflowExecutionStatus.ACTIONS_DONE, null);
        when(executionRepository.findByTenantIdOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(List.of(row, foreign));

        List<WorkflowExecutionView> views = service.listExecutions(TENANT, 9999);

        assertEquals(1, views.size());
        assertEquals("PARTIAL_FAILURE", views.get(0).status());
        assertEquals("r1", views.get(0).ruleId());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(executionRepository).findByTenantIdOrderByCreatedAtDesc(eq(TENANT), captor.capture());
        assertEquals(200, captor.getValue().getPageSize());
    }

    // ------------------------------------------------- filtered list (Wave T4)

    private static WorkflowExecution execution(String id, String tenantId, String ruleId,
                                               WorkflowExecutionStatus status) {
        WorkflowExecution row = new WorkflowExecution(tenantId, ruleId, "leave.decided", "{}",
                status, null);
        row.setId(id);
        return row;
    }

    @Test
    void listExecutionsFiltersByRuleAndStatus() {
        when(executionRepository.findByTenantIdAndRuleIdAndStatusOrderByCreatedAtDesc(
                        eq(TENANT), eq("r1"), eq(WorkflowExecutionStatus.ACTIONS_DONE), any(Pageable.class)))
                .thenReturn(List.of(
                        execution("x1", TENANT, "r1", WorkflowExecutionStatus.ACTIONS_DONE),
                        execution("x2", TENANT, "r2", WorkflowExecutionStatus.ACTIONS_DONE),
                        execution("x3", TENANT, "r1", WorkflowExecutionStatus.PARTIAL_FAILURE),
                        execution("x4", "tenant-2", "r1", WorkflowExecutionStatus.ACTIONS_DONE)));

        List<WorkflowExecutionView> views = service.listExecutions(
                TENANT, " r1 ", "ACTIONS_DONE", 10);

        assertEquals(1, views.size());
        assertEquals("x1", views.get(0).id());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(executionRepository).findByTenantIdAndRuleIdAndStatusOrderByCreatedAtDesc(
                eq(TENANT), eq("r1"), eq(WorkflowExecutionStatus.ACTIONS_DONE), captor.capture());
        assertEquals(10, captor.getValue().getPageSize());
    }

    @Test
    void listExecutionsFiltersByRuleOnlyAndStatusOnly() {
        when(executionRepository.findByTenantIdAndRuleIdOrderByCreatedAtDesc(
                        eq(TENANT), eq("r9"), any(Pageable.class)))
                .thenReturn(List.of(execution("x1", TENANT, "r9", WorkflowExecutionStatus.EVALUATED)));
        when(executionRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                        eq(TENANT), eq(WorkflowExecutionStatus.SKIPPED_NO_MATCH), any(Pageable.class)))
                .thenReturn(List.of(execution("x2", TENANT, "r1", WorkflowExecutionStatus.SKIPPED_NO_MATCH)));

        assertEquals(1, service.listExecutions(TENANT, "r9", null, 5).size());
        assertEquals("x2", service.listExecutions(TENANT, null, "SKIPPED_NO_MATCH", 5).get(0).id());
        verify(executionRepository).findByTenantIdAndRuleIdOrderByCreatedAtDesc(
                eq(TENANT), eq("r9"), any(Pageable.class));
        verify(executionRepository).findByTenantIdAndStatusOrderByCreatedAtDesc(
                eq(TENANT), eq(WorkflowExecutionStatus.SKIPPED_NO_MATCH), any(Pageable.class));
    }

    @Test
    void listExecutionsBlankFiltersFallBackToTenantFinder() {
        when(executionRepository.findByTenantIdOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(List.of(execution("x1", TENANT, "r1", WorkflowExecutionStatus.EVALUATED)));

        List<WorkflowExecutionView> views = service.listExecutions(TENANT, " ", " ", 0);

        assertEquals(1, views.size());
        verify(executionRepository).findByTenantIdOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class));
        verify(executionRepository, never()).findByTenantIdAndRuleIdOrderByCreatedAtDesc(
                any(), any(), any(Pageable.class));
        verify(executionRepository, never()).findByTenantIdAndStatusOrderByCreatedAtDesc(
                any(), any(WorkflowExecutionStatus.class), any(Pageable.class));
    }

    @Test
    void listExecutionsRejectsUnknownStatusWith400() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listExecutions(TENANT, null, "BOGUS", 10));

        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
        verify(executionRepository, never()).findByTenantIdOrderByCreatedAtDesc(any(), any(Pageable.class));
        verify(executionRepository, never()).findByTenantIdAndRuleIdAndStatusOrderByCreatedAtDesc(
                any(), any(), any(WorkflowExecutionStatus.class), any(Pageable.class));
    }

    @Test
    void listExecutionsDefaultLimitIsFifty() {
        when(executionRepository.findByTenantIdOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(List.of());

        service.listExecutions(TENANT, 0);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(executionRepository).findByTenantIdOrderByCreatedAtDesc(eq(TENANT), captor.capture());
        assertEquals(50, captor.getValue().getPageSize());
    }
}
