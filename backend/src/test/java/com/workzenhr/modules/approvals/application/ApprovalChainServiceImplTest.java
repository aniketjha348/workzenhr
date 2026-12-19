package com.workzenhr.modules.approvals.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.domain.ApprovalDelegation;
import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import com.workzenhr.modules.approvals.domain.ApprovalWorkflow;
import com.workzenhr.modules.approvals.domain.ApproverType;
import com.workzenhr.modules.approvals.infrastructure.ApprovalStepRepository;
import com.workzenhr.modules.approvals.infrastructure.ApprovalWorkflowRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the approval chain engine (Wave G implementation): level
 * normalisation, criteria matching, actor checks and chain start/decision
 * semantics. The repository layer is mocked; tenant scoping itself is covered by
 * the live integration test.
 */
class ApprovalChainServiceImplTest {

    private final ApprovalStepRepository stepRepository = mock(ApprovalStepRepository.class);
    private final ApprovalWorkflowRepository workflowRepository = mock(ApprovalWorkflowRepository.class);
    private final ApprovalWorkflowService workflowService = mock(ApprovalWorkflowService.class);
    private final ApprovalChainServiceImpl service = new ApprovalChainServiceImpl(
            stepRepository, workflowRepository, workflowService, new ObjectMapper());

    @org.junit.jupiter.api.BeforeEach
    void defaultAtomicClaimSucceeds() {
        when(stepRepository.claimDecision(anyString(), anyString(), any(), any(), any(), any(), any()))
                .thenReturn(1);
    }

    // ---------------------------------------------------------------- normalise

    @Test
    void normalizeRejectsEmptyList() {
        NormalizeLevelsResult result = service.normalizeLevels(List.of());

        assertThat(result.levels()).isEmpty();
        assertThat(result.errors()).containsExactly("At least one approval level is required.");
    }

    @Test
    void normalizeRejectsMoreThanFiveLevels() {
        List<ApprovalWorkflowLevel> levels = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            levels.add(new ApprovalWorkflowLevel(i, ApproverType.MANAGER, null, null, 1, null, null));
        }

        NormalizeLevelsResult result = service.normalizeLevels(levels);

        assertThat(result.errors()).anyMatch(error -> error.contains("at most 5 levels"));
        assertThat(result.levels()).hasSize(6);
    }

    @Test
    void normalizeClampsManagerDepthAndFlagsMissingRoleAndUser() {
        NormalizeLevelsResult result = service.normalizeLevels(List.of(
                new ApprovalWorkflowLevel(1, ApproverType.MANAGER, null, null, null, null, null),
                new ApprovalWorkflowLevel(2, ApproverType.MANAGER, null, null, 9, null, null),
                new ApprovalWorkflowLevel(3, ApproverType.MANAGER, null, null, 0, null, null),
                new ApprovalWorkflowLevel(4, ApproverType.ROLE, " ", null, null, null, null),
                new ApprovalWorkflowLevel(5, ApproverType.USER, null, null, null, null, null)));

        assertThat(result.levels()).extracting(level -> level.managerDepth())
                .containsExactly(1, 5, 1, null, null);
        assertThat(result.levels()).extracting(level -> level.order())
                .containsExactly(1, 2, 3, 4, 5);
        assertThat(result.errors()).anyMatch(error -> error.contains("Level 4 needs a role"));
        assertThat(result.errors()).anyMatch(error -> error.contains("Level 5 needs a user"));
    }

    @Test
    void normalizeFlagsInvertedDayAndAmountRanges() {
        NormalizeLevelsResult result = service.normalizeLevels(List.of(new ApprovalWorkflowLevel(
                1, ApproverType.MANAGER, null, null, 1, null,
                new ApprovalWorkflowLevelCriteria(null, new BigDecimal("5"), new BigDecimal("2"), null,
                        new BigDecimal("900"), new BigDecimal("100")))));

        assertThat(result.errors()).anyMatch(error -> error.contains("days range is inverted"));
        assertThat(result.errors()).anyMatch(error -> error.contains("amount range is inverted"));
    }

    // ---------------------------------------------------------------- matching

    @Test
    void levelWithoutCriteriaMatchesEverythingIncludingNullContext() {
        ApprovalWorkflowLevel open = new ApprovalWorkflowLevel(
                1, ApproverType.MANAGER, null, null, 1, null, null);

        assertThat(service.levelMatches(open, null)).isTrue();
        assertThat(service.levelMatches(open, new ApprovalContext(null, null, null, null))).isTrue();
        assertThat(service.levelMatches(null, new ApprovalContext(null, null, null, null))).isFalse();
    }

    @Test
    void levelCriteriaFilterByLeaveTypeDepartmentDaysAndAmount() {
        ApprovalWorkflowLevel level = new ApprovalWorkflowLevel(
                1, ApproverType.ROLE, "HR_ADMIN", null, null, null,
                new ApprovalWorkflowLevelCriteria(List.of("lt-annual"), new BigDecimal("2"),
                        new BigDecimal("5"), List.of("dep-eng"), new BigDecimal("0"),
                        new BigDecimal("10000")));

        assertThat(service.levelMatches(level,
                new ApprovalContext(new BigDecimal("3"), "lt-annual", "dep-eng", new BigDecimal("5000"))))
                .isTrue();
        assertThat(service.levelMatches(level,
                new ApprovalContext(new BigDecimal("3"), "lt-sick", "dep-eng", new BigDecimal("5000"))))
                .isFalse();
        assertThat(service.levelMatches(level,
                new ApprovalContext(new BigDecimal("3"), "lt-annual", "dep-sales", new BigDecimal("5000"))))
                .isFalse();
        assertThat(service.levelMatches(level,
                new ApprovalContext(new BigDecimal("1"), "lt-annual", "dep-eng", new BigDecimal("5000"))))
                .isFalse();
        assertThat(service.levelMatches(level,
                new ApprovalContext(new BigDecimal("3"), "lt-annual", "dep-eng", new BigDecimal("10001"))))
                .isFalse();
        // Missing request facts never satisfy a configured range.
        assertThat(service.levelMatches(level, new ApprovalContext(null, null, null, null))).isFalse();
    }

    // ---------------------------------------------------------------- actor

    @Test
    void actorCanActPrefersAssignedUserThenRole() {
        ApprovalStep step = step("step-1", ApprovalStepStatus.PENDING);
        step.setApproverUserId("user-9");
        step.setApproverRole("HR_ADMIN");

        assertThat(service.actorCanAct(step, "user-9", "EMPLOYEE")).isTrue();
        assertThat(service.actorCanAct(step, "user-8", "HR_ADMIN")).isFalse();
        assertThat(service.actorCanAct(step, null, null)).isFalse();
        assertThat(service.actorCanAct(null, "user-9", "HR_ADMIN")).isFalse();

        ApprovalStep roleOnly = step("step-2", ApprovalStepStatus.PENDING);
        roleOnly.setApproverRole("HR_ADMIN");
        assertThat(service.actorCanAct(roleOnly, "user-8", "HR_ADMIN")).isTrue();
        assertThat(service.actorCanAct(roleOnly, "user-8", "MANAGER")).isFalse();
    }

    @Test
    void currentStepIsFirstPendingOnly() {
        ApprovalStep approved = step("1", ApprovalStepStatus.APPROVED);
        ApprovalStep skipped = step("2", ApprovalStepStatus.SKIPPED);
        ApprovalStep pending = step("3", ApprovalStepStatus.PENDING);

        assertThat(service.currentStep(List.of(approved, skipped, pending))).isSameAs(pending);
        assertThat(service.currentStep(List.of(approved, skipped))).isNull();
        assertThat(service.currentStep(null)).isNull();
    }

    @Test
    void requesterIsNeverAnApprovalRecipient() {
        assertThat(service.excludeRequesterFromRecipients(List.of("u1", "u2", "u3"), "u2"))
                .containsExactly("u1", "u3");
        assertThat(service.excludeRequesterFromRecipients(List.of("u1"), null)).containsExactly("u1");
        assertThat(service.excludeRequesterFromRecipients(null, "u1")).isEmpty();
        assertThat(service.isSelfAssignedApprover("u1", "u1")).isTrue();
        assertThat(service.isSelfAssignedApprover(null, "u1")).isFalse();
    }

    // ---------------------------------------------------------------- start chain

    @Test
    void startChainSkipsLevelsWithoutResolvedApprover() {
        ApprovalWorkflow workflow = workflowOf(List.of(
                new ApprovalWorkflowLevel(1, ApproverType.MANAGER, null, null, 1, "Manager", null),
                new ApprovalWorkflowLevel(2, ApproverType.ROLE, "HR_ADMIN", null, null, "HR", null)));
        when(workflowRepository
                .findByTenantIdAndModuleAndIsActiveTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
                        "tenant-a", ApprovalModule.LEAVE))
                .thenReturn(List.of(workflow));
        when(workflowService.resolveApprover(anyString(), any(), any()))
                .thenReturn(new ResolvedApprover("mgr-1", "mgr@acme.test", "MANAGER"))
                .thenReturn(null);
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(invocation -> {
            ApprovalStep saved = invocation.getArgument(0);
            saved.setId("step-" + saved.getLevel());
            return saved;
        });

        StartChainResult result = service.startApprovalChain(new StartChainInput(
                "tenant-a", ApprovalModule.LEAVE, "leave_request", "lr-1", "emp-1",
                new ApprovalContext(new BigDecimal("2"), "lt-annual", "dep-1", null)));

        assertThat(result.started()).isTrue();
        assertThat(result.steps()).hasSize(2);
        assertThat(result.steps()).extracting(ApprovalStep::getStatus)
                .containsExactly(ApprovalStepStatus.PENDING, ApprovalStepStatus.SKIPPED);
        assertThat(result.steps()).extracting(ApprovalStep::getLevel).containsExactly(1, 2);
        assertThat(result.steps().get(0).getApproverEmail()).isEqualTo("mgr@acme.test");
        assertThat(result.steps().get(1).getApproverUserId()).isNull();
    }

    @Test
    void startChainDoesNotStartWhenNoWorkflowMatchesCriteria() {
        when(workflowRepository
                .findByTenantIdAndModuleAndIsActiveTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
                        eq("tenant-a"), eq(ApprovalModule.EXPENSE)))
                .thenReturn(List.of(workflowOf(List.of(new ApprovalWorkflowLevel(
                        1, ApproverType.MANAGER, null, null, 1, null,
                        new ApprovalWorkflowLevelCriteria(null, null, null, null,
                                new BigDecimal("50000"), null))))));

        StartChainResult result = service.startApprovalChain(new StartChainInput(
                "tenant-a", ApprovalModule.EXPENSE, "expense_claim", "ex-1", "emp-1",
                new ApprovalContext(null, null, null, new BigDecimal("100"))));

        assertThat(result.started()).isFalse();
        assertThat(result.steps()).isEmpty();
    }

    @Test
    void startChainWithNoConfiguredWorkflowIsNotStarted() {
        when(workflowRepository
                .findByTenantIdAndModuleAndIsActiveTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
                        anyString(), any()))
                .thenReturn(List.of());

        StartChainResult result = service.startApprovalChain(new StartChainInput(
                "tenant-a", ApprovalModule.LETTER, "letter_request", "l-1", "emp-1", null));

        assertThat(result.started()).isFalse();
        assertThat(result.workflowId()).isNull();
    }

    // ---------------------------------------------------------------- decisions

    @Test
    void decisionRejectsUnknownStep() {
        when(stepRepository.findByIdAndTenantId("missing", "tenant-a")).thenReturn(java.util.Optional.empty());

        assertThatThrownBy(() -> service.recordStepDecision(decision("missing", "u1", "MANAGER")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(404);
                    assertThat(error.errorCode()).isEqualTo("NOT_FOUND");
                });
    }

    @Test
    void decisionRejectsActorWhoDoesNotOwnTheStep() {
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(step("step-1", ApprovalStepStatus.PENDING)));

        assertThatThrownBy(() -> service.recordStepDecision(decision("step-1", "intruder", "MANAGER")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
    }

    @Test
    void decisionRejectsAlreadyDecidedStep() {
        ApprovalStep decided = step("step-1", ApprovalStepStatus.APPROVED);
        decided.setApproverUserId("u1");
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(decided));

        assertThatThrownBy(() -> service.recordStepDecision(decision("step-1", "u1", "MANAGER")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    @Test
    void rejectionWithoutReasonIsRejected() {
        ApprovalStep pending = step("step-1", ApprovalStepStatus.PENDING);
        pending.setApproverUserId("u1");
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(pending));

        assertThatThrownBy(() -> service.recordStepDecision(new RecordStepDecisionInput(
                "tenant-a", "step-1", "u1", "u1@acme.test", "MANAGER",
                ApprovalDecisionAction.REJECT, "   ", null)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("rejection reason");
                });
    }

    @Test
    void delegateCanDecideWhenActiveDelegationCoversTheModule() {
        ApprovalDelegationService delegations = mock(ApprovalDelegationService.class);
        when(delegations.canActFor(eq("tenant-a"), eq("u1"), eq("u2"), eq(ApprovalModule.LEAVE), any()))
                .thenReturn(true);
        service.setDelegationService(delegations);
        ApprovalStep pending = step("step-1", ApprovalStepStatus.PENDING);
        pending.setApproverUserId("u1");
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(pending));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(pending));

        RecordStepDecisionResult result = service.recordStepDecision(decision("step-1", "u2", "MANAGER"));

        assertThat(result.outcome()).isEqualTo(ChainOutcome.APPROVED);
        assertThat(pending.getStatus()).isEqualTo(ApprovalStepStatus.APPROVED);
        assertThat(pending.getActedByEmail()).isEqualTo("u2@acme.test");
    }

    @Test
    void delegateWithoutACoveringDelegationIsStillRejected() {
        ApprovalDelegationService delegations = mock(ApprovalDelegationService.class);
        when(delegations.canActFor(anyString(), anyString(), anyString(), any(), any())).thenReturn(false);
        service.setDelegationService(delegations);
        ApprovalStep pending = step("step-1", ApprovalStepStatus.PENDING);
        pending.setApproverUserId("u1");
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(pending));

        assertThatThrownBy(() -> service.recordStepDecision(decision("step-1", "u2", "MANAGER")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));
    }

    @Test
    void inboxListsDelegatedStepsWithTheDelegatorAndActiveBanners() {
        ApprovalDelegationService delegations = mock(ApprovalDelegationService.class);
        ApprovalDelegation handover = new ApprovalDelegation();
        handover.setId("d-1");
        handover.setDelegatorUserId("u9");
        handover.setDelegatorEmail("boss@acme.test");
        handover.setDelegateUserId("u1");
        handover.setDelegateEmail("me@acme.test");
        handover.setStartsAt(java.time.LocalDateTime.now().minusDays(1));
        handover.setEndsAt(java.time.LocalDateTime.now().plusDays(2));
        when(delegations.activeIncoming(eq("tenant-a"), eq("u1"), any())).thenReturn(List.of(handover));
        when(delegations.activeOutgoing(eq("tenant-a"), eq("u1"), any())).thenReturn(List.of());
        service.setDelegationService(delegations);

        ApprovalStep delegated = step("step-9", ApprovalStepStatus.PENDING);
        delegated.setApproverUserId("u9");
        when(stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                "tenant-a", ApprovalStepStatus.PENDING, "u9")).thenReturn(List.of(delegated));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(delegated));

        InboxResponse response = service.listInbox("tenant-a", "u1", "MANAGER");

        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).delegatedFromEmail()).isEqualTo("boss@acme.test");
        assertThat(response.incomingDelegations()).hasSize(1);
        assertThat(response.outgoingDelegations()).isEmpty();
    }

    @Test
    void approvalAdvancesToNextPendingStepAndCompletesOnLastStep() {
        ApprovalStep first = step("step-1", ApprovalStepStatus.PENDING);
        first.setApproverUserId("u1");
        ApprovalStep second = step("step-2", ApprovalStepStatus.PENDING);
        second.setLevel(2); // sequential levels are numbered 1, 2, 3… by chain start
        second.setApproverRole("HR_ADMIN");
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(first));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(first, second));

        RecordStepDecisionResult result = service.recordStepDecision(decision("step-1", "u1", "MANAGER"));

        assertThat(result.outcome()).isEqualTo(ChainOutcome.CONTINUE);
        assertThat(result.nextStep()).isSameAs(second);
        assertThat(first.getStatus()).isEqualTo(ApprovalStepStatus.APPROVED);
        assertThat(first.getActedAt()).isNotNull();

        ApprovalStep last = step("step-2", ApprovalStepStatus.PENDING);
        last.setLevel(2);
        last.setApproverRole("HR_ADMIN");
        when(stepRepository.findByIdAndTenantId("step-2", "tenant-a"))
                .thenReturn(java.util.Optional.of(last));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(first, last));

        RecordStepDecisionResult done = service.recordStepDecision(decision("step-2", "hr-1", "HR_ADMIN"));

        assertThat(done.outcome()).isEqualTo(ChainOutcome.APPROVED);
        assertThat(done.nextStep()).isNull();
    }

    @Test
    void rejectionSkipsRemainingPendingSteps() {
        ApprovalStep first = step("step-1", ApprovalStepStatus.PENDING);
        first.setApproverUserId("u1");
        ApprovalStep second = step("step-2", ApprovalStepStatus.PENDING);
        when(stepRepository.findByIdAndTenantId("step-1", "tenant-a"))
                .thenReturn(java.util.Optional.of(first));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(first, second));

        RecordStepDecisionResult result = service.recordStepDecision(new RecordStepDecisionInput(
                "tenant-a", "step-1", "u1", "u1@acme.test", "MANAGER",
                ApprovalDecisionAction.REJECT, "insufficient balance", null));

        assertThat(result.outcome()).isEqualTo(ChainOutcome.REJECTED);
        assertThat(first.getStatus()).isEqualTo(ApprovalStepStatus.REJECTED);
        assertThat(first.getNote()).isEqualTo("insufficient balance");
        assertThat(second.getStatus()).isEqualTo(ApprovalStepStatus.SKIPPED);
    }

    @Test
    void unknownCriteriaIdsReportsLeaveTypesAndDepartmentsOutsideReferenceData() {
        UnknownCriteriaIds unknown = service.unknownCriteriaIds(
                List.of(new ApprovalWorkflowLevel(1, ApproverType.MANAGER, null, null, 1, null,
                        new ApprovalWorkflowLevelCriteria(List.of("lt-annual", "lt-ghost"),
                                null, null, List.of("dep-ghost"), null, null))),
                java.util.Set.of("lt-annual"), java.util.Set.of("dep-eng"));

        assertThat(unknown.leaveTypeIds()).containsExactly("lt-ghost");
        assertThat(unknown.departmentIds()).containsExactly("dep-ghost");
    }

    // ---------------------------------------------------------------- helpers

    private static ApprovalStep step(String id, ApprovalStepStatus status) {
        ApprovalStep step = new ApprovalStep();
        step.setId(id);
        step.setTenantId("tenant-a");
        step.setModule(ApprovalModule.LEAVE);
        step.setEntityType("leave_request");
        step.setEntityId("lr-1");
        step.setLevel(1);
        step.setStatus(status);
        return step;
    }

    private ApprovalWorkflow workflowOf(List<ApprovalWorkflowLevel> levels) {
        ApprovalWorkflow workflow = new ApprovalWorkflow();
        workflow.setId("wf-1");
        workflow.setTenantId("tenant-a");
        workflow.setModule(ApprovalModule.LEAVE);
        workflow.setName("Leave approvals");
        workflow.setIsActive(true);
        try {
            workflow.setLevels(new ObjectMapper().writeValueAsString(levels));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        return workflow;
    }

    private static RecordStepDecisionInput decision(String stepId, String actorUserId, String role) {
        return new RecordStepDecisionInput("tenant-a", stepId, actorUserId, actorUserId + "@acme.test",
                role, ApprovalDecisionAction.APPROVE, null, null);
    }

    private static RecordStepDecisionInput rejection(String stepId, String actorUserId, String role) {
        return new RecordStepDecisionInput("tenant-a", stepId, actorUserId, actorUserId + "@acme.test",
                role, ApprovalDecisionAction.REJECT, "not approved", null);
    }

    private static ApprovalStep parallelStep(String id, int level, ApprovalMode mode, String userId,
                                             ApprovalStepStatus status) {
        ApprovalStep step = step(id, status);
        step.setLevel(level);
        step.setMode(mode.name());
        step.setApproverUserId(userId);
        return step;
    }

    // ---------------------------------------------------------------- parallel modes

    @Test
    void anyOne_singleApprovalSatisfiesLevelAndSkipsRemainingApprovers() {
        ApprovalStep a = parallelStep("s-a", 1, ApprovalMode.ANY_ONE, "u1", ApprovalStepStatus.PENDING);
        ApprovalStep b = parallelStep("s-b", 1, ApprovalMode.ANY_ONE, "u2", ApprovalStepStatus.PENDING);
        when(stepRepository.findByIdAndTenantId("s-a", "tenant-a")).thenReturn(java.util.Optional.of(a));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(a, b));

        RecordStepDecisionResult result = service.recordStepDecision(decision("s-a", "u1", "MANAGER"));

        assertThat(result.outcome()).isEqualTo(ChainOutcome.APPROVED);
        assertThat(a.getStatus()).isEqualTo(ApprovalStepStatus.APPROVED);
        assertThat(b.getStatus()).isEqualTo(ApprovalStepStatus.SKIPPED);
    }

    @Test
    void all_waitsForEveryApprover() {
        ApprovalStep a = parallelStep("s-a", 1, ApprovalMode.ALL, "u1", ApprovalStepStatus.PENDING);
        ApprovalStep b = parallelStep("s-b", 1, ApprovalMode.ALL, "u2", ApprovalStepStatus.PENDING);
        when(stepRepository.findByIdAndTenantId("s-a", "tenant-a")).thenReturn(java.util.Optional.of(a));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(a, b));

        RecordStepDecisionResult first = service.recordStepDecision(decision("s-a", "u1", "MANAGER"));

        assertThat(first.outcome()).isEqualTo(ChainOutcome.CONTINUE);
        assertThat(first.nextStep()).isSameAs(b);
        assertThat(b.getStatus()).isEqualTo(ApprovalStepStatus.PENDING);

        when(stepRepository.findByIdAndTenantId("s-b", "tenant-a")).thenReturn(java.util.Optional.of(b));
        RecordStepDecisionResult second = service.recordStepDecision(decision("s-b", "u2", "MANAGER"));

        assertThat(second.outcome()).isEqualTo(ChainOutcome.APPROVED);
        assertThat(second.nextStep()).isNull();
    }

    @Test
    void all_oneRejectionRejectsTheWholeChain() {
        ApprovalStep a = parallelStep("s-a", 1, ApprovalMode.ALL, "u1", ApprovalStepStatus.PENDING);
        ApprovalStep b = parallelStep("s-b", 1, ApprovalMode.ALL, "u2", ApprovalStepStatus.PENDING);
        when(stepRepository.findByIdAndTenantId("s-a", "tenant-a")).thenReturn(java.util.Optional.of(a));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(a, b));

        RecordStepDecisionResult result = service.recordStepDecision(rejection("s-a", "u1", "MANAGER"));

        assertThat(result.outcome()).isEqualTo(ChainOutcome.REJECTED);
        assertThat(a.getStatus()).isEqualTo(ApprovalStepStatus.REJECTED);
        assertThat(b.getStatus()).isEqualTo(ApprovalStepStatus.SKIPPED);
    }

    @Test
    void parallelMemberCannotOutrunAnEarlierPendingLevel() {
        ApprovalStep earlier = parallelStep("s-0", 1, ApprovalMode.SINGLE, "u0", ApprovalStepStatus.PENDING);
        ApprovalStep member = parallelStep("s-a", 2, ApprovalMode.ANY_ONE, "u1", ApprovalStepStatus.PENDING);
        when(stepRepository.findByIdAndTenantId("s-a", "tenant-a")).thenReturn(java.util.Optional.of(member));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(earlier, member));

        assertThatThrownBy(() -> service.recordStepDecision(decision("s-a", "u1", "MANAGER")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    @Test
    void inboxOnlyListsTheActionableLevel() {
        ApprovalStep level1 = step("s-1", ApprovalStepStatus.PENDING);
        ApprovalStep level2 = step("s-2", ApprovalStepStatus.PENDING);
        level2.setLevel(2);
        when(stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                "tenant-a", ApprovalStepStatus.PENDING, "u1")).thenReturn(List.of(level1, level2));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(level1, level2));

        InboxResponse inbox = service.listInbox("tenant-a", "u1", null);

        // The level-2 approver is not owed a decision until level 1 settles
        // (the engine answers 409), so listing it would be a dead button.
        assertThat(inbox.rows()).extracting(InboxRow::id).containsExactly("s-1");
    }

    @Test
    void inboxKeepsParallelSiblingsAtTheActionableLevel() {
        ApprovalStep first = step("s-1", ApprovalStepStatus.PENDING);
        ApprovalStep sibling = step("s-2", ApprovalStepStatus.PENDING);
        when(stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                "tenant-a", ApprovalStepStatus.PENDING, "u1")).thenReturn(List.of(first, sibling));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(first, sibling));

        InboxResponse inbox = service.listInbox("tenant-a", "u1", null);

        assertThat(inbox.rows()).extracting(InboxRow::id).containsExactly("s-1", "s-2");
    }

    @Test
    void inboxTitlesExpenseRowsFromTheExpenseSummaryPort() {
        ApprovalStep expenseStep = step("s-9", ApprovalStepStatus.PENDING);
        expenseStep.setModule(ApprovalModule.EXPENSE);
        expenseStep.setEntityType("EXPENSE_CLAIM");
        expenseStep.setEntityId("claim-1");
        when(stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                "tenant-a", ApprovalStepStatus.PENDING, "u1")).thenReturn(List.of(expenseStep));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "EXPENSE_CLAIM", "claim-1")).thenReturn(List.of(expenseStep));
        com.workzenhr.platform.tenant.ExpenseApprovalSummaryPort summaries =
                (tenantId, claimId) -> java.util.Optional.of(
                        new com.workzenhr.platform.tenant.ExpenseApprovalSummaryPort.ExpenseApprovalSummary(
                                "Asha Rao", "Airport taxi", "TRAVEL", "1250.00", "2026-12-20"));
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.workzenhr.platform.tenant.ExpenseApprovalSummaryPort>
                provider = mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(summaries);
        ApprovalChainServiceImpl wired = new ApprovalChainServiceImpl(stepRepository, workflowRepository,
                workflowService, new ObjectMapper(), null, null, provider, null);

        InboxRow row = wired.listInbox("tenant-a", "u1", null).rows().get(0);

        assertThat(row.title()).isEqualTo("Asha Rao · Airport taxi");
        assertThat(row.detail()).isEqualTo("TRAVEL · 1250.00 · 2026-12-20 · Level 1");
        assertThat(row.link()).isEqualTo("/app/expenses?claim=claim-1");
    }

    @Test
    void inboxTitlesCorrectionRowsFromTheCorrectionSummaryPort() {
        ApprovalStep correctionStep = step("s-10", ApprovalStepStatus.PENDING);
        correctionStep.setModule(ApprovalModule.ATTENDANCE_CORRECTION);
        correctionStep.setEntityType("ATTENDANCE_CORRECTION");
        correctionStep.setEntityId("corr-1");
        when(stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                "tenant-a", ApprovalStepStatus.PENDING, "u1")).thenReturn(List.of(correctionStep));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "ATTENDANCE_CORRECTION", "corr-1")).thenReturn(List.of(correctionStep));
        com.workzenhr.platform.tenant.CorrectionApprovalSummaryPort summaries =
                (tenantId, correctionId) -> java.util.Optional.of(
                        new com.workzenhr.platform.tenant.CorrectionApprovalSummaryPort.CorrectionApprovalSummary(
                                "Asha Rao", "2026-12-11", "09:12", "18:05", "Forgot to punch out"));
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.workzenhr.platform.tenant.CorrectionApprovalSummaryPort>
                provider = mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(summaries);
        ApprovalChainServiceImpl wired = new ApprovalChainServiceImpl(stepRepository, workflowRepository,
                workflowService, new ObjectMapper(), null, null, null, provider);

        InboxRow row = wired.listInbox("tenant-a", "u1", null).rows().get(0);

        assertThat(row.title()).isEqualTo("Asha Rao · Attendance correction");
        assertThat(row.detail()).isEqualTo("2026-12-11 · in 09:12 · out 18:05 · Level 1");
        assertThat(row.link()).isEqualTo("/app/attendance?tab=corrections");
    }

    @Test
    void legacyRowWithoutModeStillBehavesSequentially() {
        ApprovalStep legacy = step("s-1", ApprovalStepStatus.PENDING);
        legacy.setApproverUserId("u1"); // mode null, level 1
        when(stepRepository.findByIdAndTenantId("s-1", "tenant-a")).thenReturn(java.util.Optional.of(legacy));
        when(stepRepository.save(any(ApprovalStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(legacy));

        RecordStepDecisionResult result = service.recordStepDecision(decision("s-1", "u1", "MANAGER"));

        assertThat(result.outcome()).isEqualTo(ChainOutcome.APPROVED);
    }

    // ---------------------------------------------------------------- chain read access (SEC-02)

    private List<ApprovalStep> chainWithPendingApprover() {
        ApprovalStep step = step("s-1", ApprovalStepStatus.PENDING);
        step.setApproverRole("HR_ADMIN");
        step.setApproverEmail("hr@example.com");
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(step));
        return List.of(step);
    }

    @Test
    void chainRejectsUnrelatedTenantUser() {
        chainWithPendingApprover();

        assertThatThrownBy(() -> service.getChain("tenant-a", "leave_request", "lr-1",
                "stranger@example.com", "EMPLOYEE", List.of("leave:request")))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.errorCode()).isEqualTo(ErrorCodes.FORBIDDEN);
                    assertThat(be.status()).isEqualTo(403);
                });
    }

    @Test
    void chainAllowsNamedApproverActedActorAndRoleTarget() {
        ApprovalStep decided = step("s-0", ApprovalStepStatus.APPROVED);
        decided.setApproverEmail("approver@example.com");
        decided.setActedByEmail("past@example.com");
        ApprovalStep pending = step("s-1", ApprovalStepStatus.PENDING);
        pending.setApproverRole("HR_ADMIN");
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of(decided, pending));

        assertThat(service.getChain("tenant-a", "leave_request", "lr-1",
                "APPROVER@example.com", "EMPLOYEE", List.of()).steps()).hasSize(2);
        assertThat(service.getChain("tenant-a", "leave_request", "lr-1",
                "past@example.com", "EMPLOYEE", List.of()).steps()).hasSize(2);
        assertThat(service.getChain("tenant-a", "leave_request", "lr-1",
                "any-hr@example.com", "HR_ADMIN", List.of()).steps()).hasSize(2);
    }

    @Test
    void chainAllowsManagePermissionOrOwnerWildcard() {
        chainWithPendingApprover();

        assertThat(service.getChain("tenant-a", "leave_request", "lr-1",
                "ops@example.com", "HR_MANAGER", List.of("approvals:manage")).steps()).hasSize(1);
        assertThat(service.getChain("tenant-a", "leave_request", "lr-1",
                "owner@example.com", "OWNER", List.of("*")).steps()).hasSize(1);
    }

    @Test
    void emptyChainIsReadableWithoutStepsBecauseNothingIsDisclosed() {
        when(stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                "tenant-a", "leave_request", "lr-1")).thenReturn(List.of());

        ApprovalChainResponse response = service.getChain("tenant-a", "leave_request", "lr-1",
                "stranger@example.com", "EMPLOYEE", List.of());

        assertThat(response.steps()).isEmpty();
        assertThat(response.currentStepId()).isNull();
    }
}
