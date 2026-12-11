package com.workzenhr.modules.notifications.workflow.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowExecutionRepository;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowRuleRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

/**
 * V26 rule versioning: bump on substantive patches only (event / conditions /
 * actions / effective-enabled); name-only, identical resubmission, no-flip
 * enable and soft delete do not bump.
 */
class WorkflowRuleVersioningTest {

    private static final String TENANT = "tenant-1";
    private static final String ACTIONS =
            "[{\"type\":\"EMAIL\",\"to\":\"hr@example.com\",\"subject\":\"Hi\"}]";
    private static final String FIELD_UPDATE_ACTIONS =
            "[{\"type\":\"FIELD_UPDATE\",\"employeeId\":\"${employeeId}\","
                    + "\"field\":\"departmentId\",\"value\":\"dept-9\"}]";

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

    private WorkflowRule existingRule(int versionNo) {
        WorkflowRule rule = new WorkflowRule(TENANT, "Leave alerts", "leave.decided",
                "{\"status\":\"APPROVED\"}", ACTIONS, true, "user-1");
        rule.setId("r1");
        rule.setVersionNo(versionNo);
        return rule;
    }

    private void givenExisting(WorkflowRule rule) {
        when(ruleRepository.findByIdAndTenantIdAndDeletedAtIsNull("r1", TENANT))
                .thenReturn(Optional.of(rule));
    }

    private static UpsertWorkflowRuleRequest sameAs(WorkflowRule rule) {
        return new UpsertWorkflowRuleRequest(rule.getName(), rule.getEventType(),
                rule.getConditionsJson(), rule.getActionsJson(), null);
    }

    @Test
    void createStartsAtVersionOne() {
        WorkflowRuleView view = service.createRule(TENANT, "user-1",
                new UpsertWorkflowRuleRequest("N", "leave.decided", null, ACTIONS, null));
        assertEquals(1, view.versionNo());
    }

    @Test
    void identicalResubmissionDoesNotBump() {
        WorkflowRule existing = existingRule(4);
        givenExisting(existing);

        WorkflowRuleView view = service.updateRule(TENANT, "r1", sameAs(existing));

        assertEquals(4, view.versionNo());
        assertEquals(4, existing.getVersionNo());
    }

    @Test
    void nameOnlyChangeDoesNotBump() {
        WorkflowRule existing = existingRule(4);
        givenExisting(existing);
        UpsertWorkflowRuleRequest renamed = new UpsertWorkflowRuleRequest(
                "Renamed", existing.getEventType(), existing.getConditionsJson(),
                existing.getActionsJson(), null);

        WorkflowRuleView view = service.updateRule(TENANT, "r1", renamed);

        assertEquals("Renamed", view.name());
        assertEquals(4, view.versionNo());
    }

    @Test
    void conditionsChangeBumps() {
        WorkflowRule existing = existingRule(4);
        givenExisting(existing);

        WorkflowRuleView view = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest(existing.getName(), existing.getEventType(),
                        "{\"status\":\"REJECTED\"}", existing.getActionsJson(), null));

        assertEquals(5, view.versionNo());
    }

    @Test
    void clearingConditionsBumpsButBlankVsNullDoesNot() {
        WorkflowRule existing = existingRule(4);
        givenExisting(existing);

        WorkflowRuleView cleared = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest(existing.getName(), existing.getEventType(),
                        null, existing.getActionsJson(), null));
        assertEquals(5, cleared.versionNo(), "conditions present -> null is substantive");

        WorkflowRule matchAll = existingRule(4);
        matchAll.setConditionsJson(null);
        givenExisting(matchAll);
        WorkflowRuleView stillNull = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest(matchAll.getName(), matchAll.getEventType(),
                        "  ", matchAll.getActionsJson(), null));
        assertEquals(4, stillNull.versionNo(), "blank conditions == null conditions (match-all)");
    }

    @Test
    void actionsChangeBumpsIncludingFieldUpdateActions() {
        WorkflowRule existing = existingRule(2);
        givenExisting(existing);

        WorkflowRuleView view = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest(existing.getName(), existing.getEventType(),
                        existing.getConditionsJson(), FIELD_UPDATE_ACTIONS, null));

        assertEquals(3, view.versionNo());
    }

    @Test
    void eventChangeBumps() {
        WorkflowRule existing = existingRule(2);
        givenExisting(existing);

        WorkflowRuleView view = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest(existing.getName(), "payroll.run.paid",
                        existing.getConditionsJson(), existing.getActionsJson(), null));

        assertEquals(3, view.versionNo());
    }

    @Test
    void enabledFlipViaUpdateBumpsButNullKeepsAndDoesNot() {
        WorkflowRule existing = existingRule(3);
        givenExisting(existing);

        WorkflowRuleView kept = service.updateRule(TENANT, "r1", sameAs(existing));
        assertEquals(3, kept.versionNo());

        WorkflowRuleView flipped = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest(existing.getName(), existing.getEventType(),
                        existing.getConditionsJson(), existing.getActionsJson(), false));
        assertEquals(4, flipped.versionNo());
    }

    @Test
    void setEnabledFlipBumpsAndNoFlipDoesNot() {
        WorkflowRule existing = existingRule(6);
        givenExisting(existing);

        assertEquals(6, service.setEnabled(TENANT, "r1", true).versionNo(), "already enabled: no flip");
        assertEquals(7, service.setEnabled(TENANT, "r1", false).versionNo(), "flip to disabled bumps");
        assertEquals(7, service.setEnabled(TENANT, "r1", false).versionNo(), "second no-flip keeps");
    }

    @Test
    void softDeleteDisablesWithoutBumping() {
        WorkflowRule existing = existingRule(5);
        givenExisting(existing);

        WorkflowRuleView view = service.deleteRule(TENANT, "r1");

        assertEquals(5, view.versionNo());
        assertEquals(false, view.enabled());
    }

    @Test
    void legacyZeroVersionIsNormalisedToOneOnRead() {
        WorkflowRule existing = existingRule(0);
        givenExisting(existing);

        // name-only edit: no bump, but the view normalises the legacy 0 to 1
        WorkflowRuleView view = service.updateRule(TENANT, "r1",
                new UpsertWorkflowRuleRequest("Renamed", existing.getEventType(),
                        existing.getConditionsJson(), existing.getActionsJson(), null));

        assertEquals(1, view.versionNo());
    }

    @Test
    void executionsMapTheVersionSnapshotAndLegacyNullStaysNull() {
        WorkflowExecution stamped = new WorkflowExecution(TENANT, "r1", 3, "leave.decided",
                "{}", WorkflowExecutionStatus.ACTIONS_DONE, null);
        WorkflowExecution legacy = new WorkflowExecution(TENANT, "r1", "leave.decided",
                "{}", WorkflowExecutionStatus.EVALUATED, null);
        when(executionRepository.findByTenantIdOrderByCreatedAtDesc(eq(TENANT), any(Pageable.class)))
                .thenReturn(List.of(stamped, legacy));

        List<WorkflowExecutionView> views = service.listExecutions(TENANT, 50);

        assertEquals(2, views.size());
        assertEquals(Integer.valueOf(3), views.get(0).ruleVersionNo());
        assertNull(views.get(1).ruleVersionNo());
    }
}
