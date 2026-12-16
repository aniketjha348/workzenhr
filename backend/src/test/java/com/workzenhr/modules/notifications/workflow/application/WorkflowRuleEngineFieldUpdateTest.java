package com.workzenhr.modules.notifications.workflow.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.notifications.application.NotificationDeliveryService;
import com.workzenhr.modules.notifications.infrastructure.DirectUserNotificationSender;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowExecutionRepository;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowRuleRepository;
import com.workzenhr.platform.tenant.EmployeeFieldUpdatePort;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * V26 FIELD_UPDATE dispatch: substitution, field allowlist, absent-port and
 * rejection handling, sibling isolation, and rule-version stamping.
 */
class WorkflowRuleEngineFieldUpdateTest {

    private static final String TENANT = "tenant-1";
    private static final String EVENT = "leave.decided";

    private WorkflowRuleRepository ruleRepository;
    private WorkflowExecutionRepository executionRepository;
    private WebhookOutboxPort webhookOutboxPort;
    private FakeFieldUpdatePort fieldUpdatePort;
    private WorkflowRuleEngineImpl engine;

    /** Recording fake port: captures the call and returns a scripted result. */
    private static final class FakeFieldUpdatePort implements EmployeeFieldUpdatePort {
        final List<String[]> calls = new ArrayList<>();
        UpdateResult result = UpdateResult.ok();
        RuntimeException failure;

        @Override
        public UpdateResult updateField(String tenantId, String employeeId, String field,
                                        String value, String actorEmail) {
            calls.add(new String[]{tenantId, employeeId, field, value, actorEmail});
            if (failure != null) {
                throw failure;
            }
            return result;
        }
    }

    @BeforeEach
    void setUp() {
        ruleRepository = mock(WorkflowRuleRepository.class);
        executionRepository = mock(WorkflowExecutionRepository.class);
        webhookOutboxPort = mock(WebhookOutboxPort.class);
        fieldUpdatePort = new FakeFieldUpdatePort();
        engine = engineWith(fieldUpdatePort);
        when(executionRepository.save(any(WorkflowExecution.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @SuppressWarnings("unchecked")
    private WorkflowRuleEngineImpl engineWith(EmployeeFieldUpdatePort port) {
        ObjectProvider<EmployeeFieldUpdatePort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);
        return new WorkflowRuleEngineImpl(ruleRepository, executionRepository,
                mock(MailPort.class), webhookOutboxPort,
                mock(NotificationDeliveryService.class), mock(DirectUserNotificationSender.class),
                provider, new ObjectMapper());
    }

    private static WorkflowRule rule(String id, String actionsJson) {
        WorkflowRule rule = new WorkflowRule(TENANT, "Rule " + id, EVENT,
                null, actionsJson, true, "user-1");
        rule.setId(id);
        return rule;
    }

    private void givenRules(WorkflowRule... rules) {
        when(ruleRepository.findByTenantIdAndEventTypeAndEnabledTrueAndDeletedAtIsNull(
                TENANT, EVENT)).thenReturn(List.of(rules));
    }

    private WorkflowExecution onlyExecution() {
        ArgumentCaptor<WorkflowExecution> captor = ArgumentCaptor.forClass(WorkflowExecution.class);
        verify(executionRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void fieldUpdateSubstitutesEmployeeAndValueAndSucceeds() {
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"${employeeId}\","
                        + "\"field\":\"departmentId\",\"value\":\"${newDepartmentId}\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT,
                "{\"employeeId\":\"emp-9\",\"newDepartmentId\":\"dept-2\"}");

        assertEquals(1, result.rulesMatched());
        assertEquals(1, result.actionsSucceeded());
        assertEquals(1, fieldUpdatePort.calls.size());
        String[] call = fieldUpdatePort.calls.get(0);
        assertEquals(TENANT, call[0]);
        assertEquals("emp-9", call[1]);
        assertEquals("departmentId", call[2]);
        assertEquals("dept-2", call[3]);
        assertNull(call[4], "engine passes a null (system) actor");
        WorkflowExecution execution = onlyExecution();
        assertEquals(WorkflowExecutionStatus.ACTIONS_DONE, execution.getStatus());
        assertTrue(execution.getDetailJson().contains("\"type\":\"field_update\""),
                execution.getDetailJson());
    }

    @Test
    void fieldUpdateLiteralValueAndPayloadEmployeeFallback() {
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"field\":\"managerId\",\"value\":\"emp-mgr\"}]"));

        engine.evaluate(TENANT, EVENT, "{\"employeeId\":\"emp-3\"}");

        assertEquals(1, fieldUpdatePort.calls.size());
        assertEquals("emp-3", fieldUpdatePort.calls.get(0)[1]);
        assertEquals("managerId", fieldUpdatePort.calls.get(0)[2]);
        assertEquals("emp-mgr", fieldUpdatePort.calls.get(0)[3]);
    }

    @Test
    void fieldNameItselfSupportsSubstitution() {
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"${targetField}\",\"value\":\"loc-7\"}]"));

        engine.evaluate(TENANT, EVENT, "{\"targetField\":\"locationId\"}");

        assertEquals(1, fieldUpdatePort.calls.size());
        assertEquals("locationId", fieldUpdatePort.calls.get(0)[2]);
        assertEquals("loc-7", fieldUpdatePort.calls.get(0)[3]);
    }

    @Test
    void unknownFieldIsRejectedBeforeThePortIsCalled() {
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"salaryMonthly\",\"value\":\"999\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(0, result.actionsSucceeded());
        assertEquals(1, result.actionsFailed());
        assertTrue(fieldUpdatePort.calls.isEmpty());
        WorkflowExecution execution = onlyExecution();
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, execution.getStatus());
        assertTrue(execution.getDetailJson().contains("not allowed"), execution.getDetailJson());
    }

    @Test
    void blankEmployeeOrValueAfterSubstitutionIsRejectedBeforeThePort() {
        givenRules(
                rule("r1", "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"${missing}\","
                        + "\"field\":\"departmentId\",\"value\":\"dept-1\"}]"),
                rule("r2", "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"departmentId\",\"value\":\"${missingDept}\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(2, result.actionsFailed());
        assertTrue(fieldUpdatePort.calls.isEmpty());
    }

    @Test
    void absentPortIsARecordedPartialFailureNotAnException() {
        WorkflowRuleEngineImpl noPortEngine = engineWith(null);
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"locationId\",\"value\":\"loc-1\"}]"));

        WorkflowEvaluationResult result = noPortEngine.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.actionsFailed());
        WorkflowExecution execution = onlyExecution();
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, execution.getStatus());
        assertTrue(execution.getDetailJson().contains("port unavailable"), execution.getDetailJson());
    }

    @Test
    void portRejectionIsRecordedWithItsPayloadFreeReason() {
        fieldUpdatePort.result = EmployeeFieldUpdatePort.UpdateResult.failed("manager not found");
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"managerId\",\"value\":\"emp-x\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.actionsFailed());
        WorkflowExecution execution = onlyExecution();
        assertTrue(execution.getDetailJson().contains("manager not found"), execution.getDetailJson());
    }

    @Test
    void portThrowingIsIsolatedAndSiblingActionsStillRun() {
        fieldUpdatePort.failure = new IllegalStateException("repository exploded");
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"departmentId\",\"value\":\"dept-1\"},"
                        + "{\"type\":\"WEBHOOK\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.actionsSucceeded());
        assertEquals(1, result.actionsFailed());
        verify(webhookOutboxPort).enqueue(eq(TENANT), eq("leave.decided.outbound"), anyString());
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, onlyExecution().getStatus());
    }

    @Test
    void executionStampsTheEvaluatedRuleVersion() {
        WorkflowRule versioned = rule("r7",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"designationId\",\"value\":\"desig-2\"}]");
        versioned.setVersionNo(7);
        givenRules(versioned);

        engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(Integer.valueOf(7), onlyExecution().getRuleVersionNo());
    }

    @Test
    void legacyConstructorWithoutPortProviderFailsFieldUpdateRecorded() {
        WorkflowRuleEngineImpl legacy = new WorkflowRuleEngineImpl(ruleRepository, executionRepository,
                mock(MailPort.class), webhookOutboxPort, mock(NotificationDeliveryService.class),
                mock(DirectUserNotificationSender.class), new ObjectMapper());
        givenRules(rule("r1",
                "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"emp-1\","
                        + "\"field\":\"departmentId\",\"value\":\"dept-1\"}]"));

        WorkflowEvaluationResult result = legacy.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.actionsFailed());
        assertTrue(fieldUpdatePort.calls.isEmpty());
    }
}
