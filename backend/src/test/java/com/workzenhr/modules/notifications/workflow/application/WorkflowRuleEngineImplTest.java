package com.workzenhr.modules.notifications.workflow.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import com.workzenhr.modules.notifications.application.NotifyEmployeeUserRequest;
import com.workzenhr.modules.notifications.application.NotifyPermissionHoldersRequest;
import com.workzenhr.modules.notifications.infrastructure.DirectUserNotificationSender;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowExecutionRepository;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowRuleRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorkflowRuleEngineImplTest {

    private static final String TENANT = "tenant-1";
    private static final String EVENT = "leave.decided";
    private static final String EMAIL_ACTION =
            "[{\"type\":\"EMAIL\",\"to\":\"hr@example.com\",\"subject\":\"Hi\"}]";

    private WorkflowRuleRepository ruleRepository;
    private WorkflowExecutionRepository executionRepository;
    private MailPort mailPort;
    private WebhookOutboxPort webhookOutboxPort;
    private NotificationDeliveryService notificationDelivery;
    private DirectUserNotificationSender directUserSender;
    private WorkflowRuleEngineImpl engine;

    @BeforeEach
    void setUp() {
        ruleRepository = mock(WorkflowRuleRepository.class);
        executionRepository = mock(WorkflowExecutionRepository.class);
        mailPort = mock(MailPort.class);
        webhookOutboxPort = mock(WebhookOutboxPort.class);
        notificationDelivery = mock(NotificationDeliveryService.class);
        directUserSender = mock(DirectUserNotificationSender.class);
        engine = new WorkflowRuleEngineImpl(ruleRepository, executionRepository, mailPort,
                webhookOutboxPort, notificationDelivery, directUserSender, new ObjectMapper());
        when(executionRepository.save(any(WorkflowExecution.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(mailPort.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());
        when(directUserSender.deliverToUser(anyString(), anyString(), anyString(),
                any(), anyString(), anyString())).thenReturn(true);
    }

    private static WorkflowRule rule(String id, String conditionsJson, String actionsJson) {
        WorkflowRule rule = new WorkflowRule(TENANT, "Rule " + id, EVENT,
                conditionsJson, actionsJson, true, "user-1");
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

    private MailPort.MailRequest onlyMail() {
        ArgumentCaptor<MailPort.MailRequest> captor = ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort).send(captor.capture());
        return captor.getValue();
    }

    // ------------------------------------------------------- condition matrix

    @Test
    void equalsMatchesStringFieldAndDispatchesEmail() {
        givenRules(rule("r1",
                "[{\"field\":\"status\",\"op\":\"equals\",\"value\":\"APPROVED\"}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{\"status\":\"APPROVED\"}");

        assertEquals(1, result.rulesMatched());
        assertEquals(1, result.actionsSucceeded());
        assertEquals(0, result.actionsFailed());
        assertEquals("hr@example.com", onlyMail().to());
        WorkflowExecution execution = onlyExecution();
        assertEquals(WorkflowExecutionStatus.ACTIONS_DONE, execution.getStatus());
        assertEquals("r1", execution.getRuleId());
        assertEquals(TENANT, execution.getTenantId());
    }

    @Test
    void missingFieldMatchesNothingForEveryOperatorIncludingNotEquals() {
        givenRules(
                rule("r1", "[{\"field\":\"status\",\"op\":\"notEquals\",\"value\":\"APPROVED\"}]", EMAIL_ACTION),
                rule("r2", "[{\"field\":\"status\",\"op\":\"equals\",\"value\":\"APPROVED\"}]", EMAIL_ACTION),
                rule("r3", "[{\"field\":\"status\",\"op\":\"in\",\"values\":[\"APPROVED\"]}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{\"other\":1}");

        assertEquals(0, result.rulesMatched());
        verify(mailPort, never()).send(any());
        verify(executionRepository, never()).save(any());
    }

    @Test
    void notEqualsMatchesWhenFieldPresentAndDifferent() {
        givenRules(rule("r1",
                "[{\"field\":\"status\",\"op\":\"notEquals\",\"value\":\"APPROVED\"}]", EMAIL_ACTION));

        engine.evaluate(TENANT, EVENT, "{\"status\":\"REJECTED\"}");

        assertEquals("hr@example.com", onlyMail().to());
    }

    @Test
    void inMatchesNumericValuesNumerically() {
        givenRules(rule("r1",
                "[{\"field\":\"days\",\"op\":\"in\",\"values\":[1,2,3]}]", EMAIL_ACTION));

        engine.evaluate(TENANT, EVENT, "{\"days\":2}");

        assertEquals("hr@example.com", onlyMail().to());
    }

    @Test
    void inDoesNotMatchValueOutsideList() {
        givenRules(rule("r1",
                "[{\"field\":\"days\",\"op\":\"in\",\"values\":[1,2,3]}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{\"days\":9}");

        assertEquals(0, result.rulesMatched());
        verify(mailPort, never()).send(any());
        verify(executionRepository, never()).save(any());
    }

    @Test
    void numericPayloadEqualsNumericStringConditionAndBooleanMatches() {
        givenRules(
                rule("r1", "[{\"field\":\"days\",\"value\":\"2\"}]", EMAIL_ACTION),
                rule("r2", "[{\"field\":\"urgent\",\"value\":true}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT,
                "{\"days\":2,\"urgent\":true}");

        assertEquals(2, result.rulesMatched());
        assertEquals(2, result.actionsSucceeded());
    }

    @Test
    void predicatesAreAndedOneFalseRejectsWholeRule() {
        givenRules(rule("r1",
                "[{\"field\":\"status\",\"value\":\"APPROVED\"},"
                        + "{\"field\":\"type\",\"value\":\"SICK\"}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT,
                "{\"status\":\"APPROVED\",\"type\":\"ANNUAL\"}");

        assertEquals(0, result.rulesMatched());
        verify(mailPort, never()).send(any());
    }

    @Test
    void flatShorthandAndSinglePredicateObjectFormsMatch() {
        givenRules(
                rule("r1", "{\"status\":\"APPROVED\"}", EMAIL_ACTION),
                rule("r2", "{\"type\":{\"op\":\"in\",\"values\":[\"SICK\",\"CASUAL\"]}}", EMAIL_ACTION),
                rule("r3", "{\"field\":\"status\",\"op\":\"equals\",\"value\":\"APPROVED\"}",
                        EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT,
                "{\"status\":\"APPROVED\",\"type\":\"SICK\"}");

        assertEquals(3, result.rulesMatched());
    }

    @Test
    void nullConditionsMatchAllAndNestedPayloadFieldNeverMatches() {
        givenRules(
                rule("r1", null, EMAIL_ACTION),
                rule("r2", "[{\"field\":\"meta\",\"value\":\"x\"}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT,
                "{\"meta\":{\"x\":1}}");

        assertEquals(1, result.rulesMatched());
        verify(mailPort).send(any(MailPort.MailRequest.class));
    }

    // ------------------------------------------------------------- malformed

    @Test
    void malformedConditionsAreSkippedWithExecutionRowAndNoActions() {
        givenRules(
                rule("bad-json", "{not json", EMAIL_ACTION),
                rule("bad-op", "[{\"field\":\"status\",\"op\":\"contains\",\"value\":\"A\"}]", EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{\"status\":\"APPROVED\"}");

        assertEquals(0, result.rulesMatched());
        assertEquals(2, result.malformedSkipped());
        assertEquals(2, result.executionsPersisted());
        verify(mailPort, never()).send(any());
        ArgumentCaptor<WorkflowExecution> captor = ArgumentCaptor.forClass(WorkflowExecution.class);
        verify(executionRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        for (WorkflowExecution row : captor.getAllValues()) {
            assertEquals(WorkflowExecutionStatus.SKIPPED_NO_MATCH, row.getStatus());
            assertTrue(row.getDetailJson().contains("malformed conditions_json"), row.getDetailJson());
            assertEquals("{\"status\":\"APPROVED\"}", row.getPayloadJson());
        }
    }

    @Test
    void malformedActionsDocumentIsSkippedAfterMatch() {
        givenRules(rule("r1", "{\"status\":\"APPROVED\"}", "not-an-array"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{\"status\":\"APPROVED\"}");

        assertEquals(1, result.malformedSkipped());
        assertEquals(WorkflowExecutionStatus.SKIPPED_NO_MATCH, onlyExecution().getStatus());
        verify(mailPort, never()).send(any());
    }

    @Test
    void matchedRuleWithNoActionsIsEvaluated() {
        givenRules(rule("r1", null, "[]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.rulesMatched());
        assertEquals(WorkflowExecutionStatus.EVALUATED, onlyExecution().getStatus());
    }

    // --------------------------------------------------------------- dispatch

    @Test
    void emailSubstitutesPayloadFieldsIntoRecipientSubjectAndBody() {
        givenRules(rule("r1", null,
                "[{\"type\":\"EMAIL\",\"to\":\"${email}\","
                        + "\"subject\":\"Leave ${status} for ${employeeId}\","
                        + "\"body\":\"days=${days} missing=${nope}\"}]"));

        engine.evaluate(TENANT, EVENT,
                "{\"email\":\"emp@example.com\",\"status\":\"APPROVED\",\"employeeId\":\"e7\",\"days\":2.50}");

        MailPort.MailRequest mail = onlyMail();
        assertEquals("emp@example.com", mail.to());
        assertEquals(TENANT, mail.tenantId());
        assertEquals("Leave APPROVED for e7", mail.subject());
        assertEquals("days=2.5 missing=", mail.textBody());
        assertEquals("WORKFLOW", mail.category());
    }

    @Test
    void emailNotConfiguredCountsAsFailureNotSuccess() {
        when(mailPort.send(any(MailPort.MailRequest.class)))
                .thenReturn(MailPort.MailResult.notConfigured("no transport"));
        givenRules(rule("r1", null, EMAIL_ACTION));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(0, result.actionsSucceeded());
        assertEquals(1, result.actionsFailed());
        WorkflowExecution execution = onlyExecution();
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, execution.getStatus());
        assertTrue(execution.getDetailJson().contains("NOT_CONFIGURED"), execution.getDetailJson());
    }

    @Test
    void webhookActionDefaultsToOutboundEventWithOriginalPayload() {
        givenRules(rule("r1", null, "[{\"type\":\"WEBHOOK\"}]"));

        engine.evaluate(TENANT, EVENT, "{\"status\":\"APPROVED\"}");

        verify(webhookOutboxPort).enqueue(TENANT, "leave.decided.outbound", "{\"status\":\"APPROVED\"}");
        assertEquals(WorkflowExecutionStatus.ACTIONS_DONE, onlyExecution().getStatus());
    }

    @Test
    void webhookActionUsesNamedEventWithSubstitution() {
        givenRules(rule("r1", null,
                "[{\"type\":\"WEBHOOK\",\"eventType\":\"attendance.${unit}.marked\"}]"));

        engine.evaluate(TENANT, EVENT, "{\"unit\":\"late\",\"status\":\"APPROVED\"}");

        verify(webhookOutboxPort).enqueue(TENANT, "attendance.late.marked",
                "{\"unit\":\"late\",\"status\":\"APPROVED\"}");
    }

    @Test
    void notifyEmployeeResolvesRecipientFromActionTemplate() {
        givenRules(rule("r1", null,
                "[{\"type\":\"NOTIFY\",\"employeeId\":\"${employeeId}\","
                        + "\"title\":\"Leave ${status}\",\"kind\":\"LEAVE\"}]"));

        engine.evaluate(TENANT, EVENT, "{\"employeeId\":\"emp-9\",\"status\":\"APPROVED\"}");

        ArgumentCaptor<NotifyEmployeeUserRequest> captor =
                ArgumentCaptor.forClass(NotifyEmployeeUserRequest.class);
        verify(notificationDelivery).notifyEmployeeUser(captor.capture());
        assertEquals(TENANT, captor.getValue().tenantId());
        assertEquals("emp-9", captor.getValue().employeeId());
        assertEquals("Leave APPROVED", captor.getValue().title());
        assertEquals("LEAVE", captor.getValue().kind());
    }

    @Test
    void notifyFallsBackToPayloadEmployeeId() {
        givenRules(rule("r1", null, "[{\"type\":\"NOTIFY\",\"title\":\"Hello\"}]"));

        engine.evaluate(TENANT, EVENT, "{\"employeeId\":\"emp-3\"}");

        ArgumentCaptor<NotifyEmployeeUserRequest> captor =
                ArgumentCaptor.forClass(NotifyEmployeeUserRequest.class);
        verify(notificationDelivery).notifyEmployeeUser(captor.capture());
        assertEquals("emp-3", captor.getValue().employeeId());
    }

    @Test
    void notifyPermissionHoldersAndDirectUserPathsAreUsed() {
        givenRules(
                rule("r1", null,
                        "[{\"type\":\"NOTIFY\",\"permission\":\"leave:approve\",\"title\":\"Review\"}]"),
                rule("r2", null,
                        "[{\"type\":\"NOTIFY\",\"userId\":\"user-5\",\"title\":\"Hi\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(2, result.actionsSucceeded());
        ArgumentCaptor<NotifyPermissionHoldersRequest> captor =
                ArgumentCaptor.forClass(NotifyPermissionHoldersRequest.class);
        verify(notificationDelivery).notifyPermissionHolders(captor.capture());
        assertEquals("leave:approve", captor.getValue().permission());
        verify(directUserSender).deliverToUser(eq(TENANT), eq("user-5"), eq("Hi"),
                any(), eq("SYSTEM"), eq("#/app/ess"));
    }

    @Test
    void mutedDirectUserNotificationIsAPartialFailure() {
        when(directUserSender.deliverToUser(anyString(), anyString(), anyString(),
                any(), anyString(), anyString())).thenReturn(false);
        givenRules(rule("r1", null,
                "[{\"type\":\"NOTIFY\",\"userId\":\"user-5\",\"title\":\"Hi\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.actionsFailed());
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, onlyExecution().getStatus());
    }

    // -------------------------------------------------------- failure isolation

    @Test
    void oneActionFailureDoesNotStopSiblingActions() {
        givenRules(rule("r1", null,
                "[{\"type\":\"EMAIL\",\"to\":\"${missingEmail}\",\"subject\":\"x\"},"
                        + "{\"type\":\"WEBHOOK\"},"
                        + "{\"type\":\"FAX\",\"to\":\"123\"}]"));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{\"status\":\"APPROVED\"}");

        assertEquals(1, result.actionsSucceeded());
        assertEquals(2, result.actionsFailed());
        verify(mailPort, never()).send(any());
        verify(webhookOutboxPort).enqueue(eq(TENANT), eq("leave.decided.outbound"), anyString());
        WorkflowExecution execution = onlyExecution();
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, execution.getStatus());
        assertTrue(execution.getDetailJson().contains("\"status\":\"FAILED\""), execution.getDetailJson());
        assertTrue(execution.getDetailJson().contains("\"status\":\"OK\""), execution.getDetailJson());
        assertTrue(execution.getDetailJson().contains("unknown action type"), execution.getDetailJson());
    }

    @Test
    void webhookPortThrowingIsIsolatedPerAction() {
        org.mockito.Mockito.doThrow(new IllegalStateException("bad event"))
                .when(webhookOutboxPort).enqueue(anyString(), anyString(), anyString());
        givenRules(rule("r1", null, "[{\"type\":\"WEBHOOK\"}," + EMAIL_ACTION.substring(1)));

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(1, result.actionsSucceeded());
        assertEquals(1, result.actionsFailed());
        assertEquals(WorkflowExecutionStatus.PARTIAL_FAILURE, onlyExecution().getStatus());
    }

    // --------------------------------------------------------------- no-ops

    @Test
    void blankTenantEventOrPayloadIsANoOp() {
        assertEquals(0, engine.evaluate(" ", EVENT, "{}").rulesMatched());
        assertEquals(0, engine.evaluate(TENANT, " ", "{}").rulesMatched());
        assertEquals(0, engine.evaluate(TENANT, EVENT, " ").rulesMatched());
        assertEquals(0, engine.evaluate(null, null, null).rulesMatched());
        verify(ruleRepository, never()).findByTenantIdAndEventTypeAndEnabledTrueAndDeletedAtIsNull(
                anyString(), anyString());
        verify(executionRepository, never()).save(any());
    }

    @Test
    void malformedOrNonObjectPayloadIsANoOp() {
        givenRules(rule("r1", null, EMAIL_ACTION));

        assertEquals(0, engine.evaluate(TENANT, EVENT, "{oops").rulesMatched());
        assertEquals(0, engine.evaluate(TENANT, EVENT, "[1,2]").rulesMatched());
        assertEquals(0, engine.evaluate(TENANT, EVENT, "\"text\"").rulesMatched());
        verify(mailPort, never()).send(any());
        verify(executionRepository, never()).save(any());
    }

    @Test
    void disabledDeletedAndForeignRowsReturnedByQueryAreStillSkipped() {
        WorkflowRule disabled = rule("r-off", null, EMAIL_ACTION);
        disabled.setEnabled(false);
        WorkflowRule deleted = rule("r-del", null, EMAIL_ACTION);
        deleted.setDeletedAt(java.time.Instant.now());
        WorkflowRule foreign = rule("r-foreign", null, EMAIL_ACTION);
        foreign.setTenantId("tenant-2");
        givenRules(disabled, deleted, foreign);

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(0, result.rulesMatched());
        verify(mailPort, never()).send(any());
        verify(executionRepository, never()).save(any());
    }

    @Test
    void noRulesForEventIsAnEmptyResultNotAnError() {
        givenRules();

        WorkflowEvaluationResult result = engine.evaluate(TENANT, EVENT, "{}");

        assertEquals(0, result.rulesMatched());
        assertEquals(0, result.executionsPersisted());
        verify(executionRepository, never()).save(any());
    }
}
