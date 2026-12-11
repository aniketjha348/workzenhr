package com.workzenhr.modules.approvals.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import com.workzenhr.modules.approvals.domain.ApprovalWorkflow;
import com.workzenhr.modules.approvals.infrastructure.ApprovalStepRepository;
import com.workzenhr.modules.approvals.infrastructure.ApprovalWorkflowRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Implementation of {@link ApprovalChainService} — port of TS
 * {@code approval-chain.ts} + {@code approval-workflow-start} +
 * {@code approval-workflow-decision} + {@code approval-workflow-guards}.
 *
 * <p>Behaviour mirrored: a chain starts from the tenant's oldest active
 * workflow for the module, levels are evaluated against the
 * {@link ApprovalContext} (leave type / department / days / amount ranges),
 * approvers are resolved MANAGER → ROLE → USER, levels with no resolvable
 * approver are recorded {@code SKIPPED} instead of failing the chain, a
 * decision only lands on a PENDING step by an actor that matches its user or
 * role, a rejection marks the remaining pending steps SKIPPED, and the chain
 * ends when no PENDING step is left.
 *
 * <p>Deferred (documented, not faked): inbox summary enrichment for leave /
 * expense / attendance-correction / letter / exit rows (TS joins the owning
 * modules; the fallback title/link below is the documented TS fallback),
 * notification writes, email fan-out, and the caller-joined finalisation
 * transaction (the input record carries no transaction handle).
 */
@Service
@Transactional(readOnly = true)
public class ApprovalChainServiceImpl implements ApprovalChainService {

    private static final String FALLBACK_LINK = "#/app/dashboard";

    private final ApprovalStepRepository stepRepository;
    private final ApprovalWorkflowRepository workflowRepository;
    private final ApprovalWorkflowService workflowService;
    private final ObjectMapper objectMapper;
    private final TenantAuditPort tenantAuditPort;

    /** Legacy/unit-test constructor: no audit sink wired. */
    public ApprovalChainServiceImpl(ApprovalStepRepository stepRepository,
                                    ApprovalWorkflowRepository workflowRepository,
                                    ApprovalWorkflowService workflowService,
                                    ObjectMapper objectMapper) {
        this(stepRepository, workflowRepository, workflowService, objectMapper, null);
    }

    @Autowired
    public ApprovalChainServiceImpl(ApprovalStepRepository stepRepository,
                                    ApprovalWorkflowRepository workflowRepository,
                                    ApprovalWorkflowService workflowService,
                                    ObjectMapper objectMapper,
                                    TenantAuditPort tenantAuditPort) {
        this.stepRepository = stepRepository;
        this.workflowRepository = workflowRepository;
        this.workflowService = workflowService;
        this.objectMapper = objectMapper;
        this.tenantAuditPort = tenantAuditPort;
    }

    /**
     * Best-effort approval audit ({@code approval.workflow.started} /
     * {@code approval.step.approved|rejected}). A failed audit write must never
     * undo a recorded decision, so failures are swallowed.
     */
    private void audit(String tenantId, String actorEmail, String actorRole, String action,
                       ApprovalStep step, String summary) {
        if (tenantAuditPort == null) {
            return;
        }
        try {
            tenantAuditPort.write(tenantId, actorEmail, actorRole, action,
                    step.getEntityType(), step.getEntityId(), summary, null);
        } catch (RuntimeException ignored) {
            // Audit is best-effort.
        }
    }

    @Override
    public InboxResponse listInbox(String tenantId, String userId, String role) {
        Map<String, ApprovalStep> byId = new LinkedHashMap<>();
        if (userId != null && !userId.isBlank()) {
            for (ApprovalStep step : stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                    tenantId, ApprovalStepStatus.PENDING, userId)) {
                byId.putIfAbsent(step.getId(), step);
            }
        }
        if (role != null && !role.isBlank()) {
            for (ApprovalStep step : stepRepository.findByTenantIdAndStatusAndApproverRoleOrderByCreatedAtAsc(
                    tenantId, ApprovalStepStatus.PENDING, role)) {
                byId.putIfAbsent(step.getId(), step);
            }
        }
        List<InboxRow> rows = byId.values().stream()
                .map(step -> new InboxRow(
                        step.getId(), step.getModule(), step.getEntityType(), step.getEntityId(),
                        step.getLevel(), step.getCreatedAt(),
                        // Documented TS fallback until the owning modules expose summaries.
                        step.getEntityType() + " approval",
                        "Level " + step.getLevel(),
                        FALLBACK_LINK))
                .toList();
        return new InboxResponse(rows);
    }

    @Override
    public ApprovalChainResponse getChain(String tenantId, String entityType, String entityId) {
        List<ApprovalStep> steps = stepRepository
                .findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(tenantId, entityType, entityId);
        ApprovalStep current = currentStep(steps);
        List<ApprovalChainStep> mapped = steps.stream()
                .map(step -> new ApprovalChainStep(
                        step.getId(), step.getLevel(), step.getApproverType(), step.getApproverRole(),
                        step.getApproverEmail(), step.getStatus(), step.getNote(),
                        step.getActedByEmail(), step.getActedAt()))
                .toList();
        return new ApprovalChainResponse(mapped, current == null ? null : current.getId());
    }

    @Override
    @Transactional
    public StartChainResult startApprovalChain(StartChainInput input) {
        List<ApprovalWorkflow> workflows = workflowRepository
                .findByTenantIdAndModuleAndIsActiveTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
                        input.tenantId(), input.module());
        for (ApprovalWorkflow workflow : workflows) {
            List<ApprovalWorkflowLevel> levels = parseLevels(workflow.getLevels());
            List<ApprovalWorkflowLevel> applicable = levels.stream()
                    .filter(level -> ApprovalCriteriaMatcher.matches(level, input.context()))
                    .toList();
            if (applicable.isEmpty()) {
                continue;
            }
            List<ApprovalStep> saved = new ArrayList<>();
            int order = 0;
            for (ApprovalWorkflowLevel level : applicable) {
                order++;
                ApprovalMode mode = level.effectiveMode();
                if (mode.isParallel()) {
                    saved.addAll(createParallelLevel(input, workflow, level, order, mode));
                    continue;
                }
                ResolvedApprover approver = workflowService.resolveApprover(
                        input.tenantId(), input.employeeId(), level);
                ApprovalStep step = new ApprovalStep();
                step.setTenantId(input.tenantId());
                step.setModule(input.module());
                step.setEntityType(input.entityType());
                step.setEntityId(input.entityId());
                step.setWorkflowId(workflow.getId());
                step.setLevel(order);
                step.setMode(mode.name());
                step.setApproverType(level.approverType());
                step.setApproverRole(level.approverRole());
                step.setApproverUserId(approver == null ? null : approver.userId());
                step.setApproverEmail(approver == null ? null : approver.email());
                // No eligible approver must never fail the chain (TS records a skip).
                step.setStatus(approver == null ? ApprovalStepStatus.SKIPPED : ApprovalStepStatus.PENDING);
                saved.add(stepRepository.save(step));
            }
            if (!saved.isEmpty()) {
                audit(input.tenantId(), null, null, "approval.workflow.started", saved.get(0),
                        "Approval chain started for " + input.module() + " " + input.entityId()
                                + " (" + saved.size() + " step(s))");
            }
            return new StartChainResult(true, workflow.getId(), saved);
        }
        return new StartChainResult(false, null, List.of());
    }

    @Override
    @Transactional
    public RecordStepDecisionResult recordStepDecision(RecordStepDecisionInput input) {
        ApprovalStep step = stepRepository.findByIdAndTenantId(input.stepId(), input.tenantId())
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Approval step not found."));
        if (!actorCanAct(step, input.actorUserId(), input.actorRole())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "This approval step is assigned to someone else.");
        }
        if (step.getStatus() != ApprovalStepStatus.PENDING) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409, "This approval step is already decided.");
        }
        // A parallel level opens only once the previous level is fully decided;
        // a member must not be able to out-run the earlier approvers.
        List<ApprovalStep> chain = stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                input.tenantId(), step.getEntityType(), step.getEntityId());
        if (!ApprovalLevelEvaluator.earlierLevelsSettled(chain, step.getLevel())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "An earlier approval level is still pending.");
        }

        step.setStatus(input.action() == ApprovalDecisionAction.APPROVE
                ? ApprovalStepStatus.APPROVED
                : ApprovalStepStatus.REJECTED);
        step.setNote(trimToNull(input.note()));
        step.setActedByEmail(trimToNull(input.actorEmail()));
        step.setActedAt(LocalDateTime.now());
        stepRepository.save(step);
        audit(input.tenantId(), input.actorEmail(), input.actorRole(),
                step.getStatus() == ApprovalStepStatus.APPROVED
                        ? "approval.step.approved"
                        : "approval.step.rejected",
                step, "Approval step level " + step.getLevel() + " " + step.getStatus());

        // Re-read so this level's sibling decisions are visible.
        chain = stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                input.tenantId(), step.getEntityType(), step.getEntityId());
        if (step.getStatus() == ApprovalStepStatus.REJECTED) {
            // One rejection rejects the whole chain; remaining approvers are skipped.
            for (ApprovalStep other : chain) {
                if (other.getStatus() == ApprovalStepStatus.PENDING) {
                    other.setStatus(ApprovalStepStatus.SKIPPED);
                    stepRepository.save(other);
                }
            }
            return new RecordStepDecisionResult(ChainOutcome.REJECTED, null);
        }
        // An approval may satisfy the level (ANY_ONE) or be one of several
        // required (ALL); only when the level is satisfied do the next level's
        // approvers become actionable.
        List<ApprovalStep> levelSteps = ApprovalLevelEvaluator.stepsAtLevel(chain, step.getLevel());
        if (!ApprovalLevelEvaluator.levelSatisfied(levelSteps)) {
            // The level still needs more approvers: hand back the next pending
            // sibling so the caller can surface who is still owed a decision.
            ApprovalStep pendingHere = levelSteps.stream()
                    .filter(s -> s.getStatus() == ApprovalStepStatus.PENDING)
                    .findFirst()
                    .orElse(null);
            return new RecordStepDecisionResult(ChainOutcome.CONTINUE, pendingHere);
        }
        skipRemainingAtLevel(levelSteps);
        ApprovalStep next = currentStep(chain);
        return next == null
                ? new RecordStepDecisionResult(ChainOutcome.APPROVED, null)
                : new RecordStepDecisionResult(ChainOutcome.CONTINUE, next);
    }

    /** Marks the level's still-pending approvers SKIPPED once the level is satisfied. */
    private void skipRemainingAtLevel(List<ApprovalStep> levelSteps) {
        for (ApprovalStep candidate : levelSteps) {
            if (candidate.getStatus() == ApprovalStepStatus.PENDING) {
                candidate.setStatus(ApprovalStepStatus.SKIPPED);
                stepRepository.save(candidate);
            }
        }
    }

    /**
     * Materialises one parallel level as several pending steps sharing the
     * level number and mode. With no resolvable approver the level collapses
     * to a single SKIPPED step — the same rule sequential levels use, so a
     * parallel level can never block the chain forever.
     *
     * <p>Duplicate approvers (the same person resolved twice, e.g. a role
     * whose holder is also the manager) are collapsed to one step: requiring
     * the same person to approve twice would be a deadlock.
     */
    private List<ApprovalStep> createParallelLevel(StartChainInput input, ApprovalWorkflow workflow,
                                                   ApprovalWorkflowLevel level, int order,
                                                   ApprovalMode mode) {
        List<ResolvedApprover> approvers = workflowService.resolveApprovers(
                input.tenantId(), input.employeeId(), level);
        List<ApprovalStep> created = new ArrayList<>();
        if (approvers == null || approvers.isEmpty()) {
            created.add(saveStep(input, workflow, level, order, mode, null,
                    ApprovalStepStatus.SKIPPED));
            return created;
        }
        Set<String> seenUserIds = new LinkedHashSet<>();
        for (ResolvedApprover approver : approvers) {
            if (approver == null || !seenUserIds.add(approver.userId())) {
                continue;
            }
            created.add(saveStep(input, workflow, level, order, mode, approver,
                    ApprovalStepStatus.PENDING));
        }
        if (created.isEmpty()) {
            created.add(saveStep(input, workflow, level, order, mode, null,
                    ApprovalStepStatus.SKIPPED));
        }
        return created;
    }

    private ApprovalStep saveStep(StartChainInput input, ApprovalWorkflow workflow,
                                  ApprovalWorkflowLevel level, int order, ApprovalMode mode,
                                  ResolvedApprover approver, ApprovalStepStatus status) {
        ApprovalStep step = new ApprovalStep();
        step.setTenantId(input.tenantId());
        step.setModule(input.module());
        step.setEntityType(input.entityType());
        step.setEntityId(input.entityId());
        step.setWorkflowId(workflow.getId());
        step.setLevel(order);
        step.setMode(mode.name());
        step.setApproverType(level.approverType());
        step.setApproverRole(level.approverRole());
        step.setApproverUserId(approver == null ? null : approver.userId());
        step.setApproverEmail(approver == null ? null : approver.email());
        step.setStatus(status);
        return stepRepository.save(step);
    }

    @Override
    public List<ApprovalWorkflowLevel> parseLevels(String levelsJson) {
        if (levelsJson == null || levelsJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(levelsJson, new TypeReference<List<ApprovalWorkflowLevel>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    @Override
    public NormalizeLevelsResult normalizeLevels(List<ApprovalWorkflowLevel> levels) {
        return ApprovalLevelNormalizer.normalize(levels);
    }

    @Override
    public boolean levelMatches(ApprovalWorkflowLevel level, ApprovalContext context) {
        return ApprovalCriteriaMatcher.matches(level, context);
    }

    @Override
    public ApprovalStep currentStep(List<ApprovalStep> steps) {
        return ApprovalChainGuards.currentStep(steps);
    }

    @Override
    public boolean actorCanAct(ApprovalStep step, String userId, String role) {
        return ApprovalChainGuards.actorCanAct(step, userId, role);
    }

    @Override
    public List<String> excludeRequesterFromRecipients(List<String> recipientIds, String requesterUserId) {
        return ApprovalChainGuards.excludeRequesterFromRecipients(recipientIds, requesterUserId);
    }

    @Override
    public boolean isSelfAssignedApprover(String approverUserId, String requesterUserId) {
        return ApprovalChainGuards.isSelfAssignedApprover(approverUserId, requesterUserId);
    }

    @Override
    public boolean hasNoEligibleRoleApprovers(ApprovalStep step, List<String> recipientIds,
                                              String requesterUserId) {
        return ApprovalChainGuards.hasNoEligibleRoleApprovers(step, recipientIds, requesterUserId);
    }

    @Override
    public UnknownCriteriaIds unknownCriteriaIds(List<ApprovalWorkflowLevel> levels,
                                                 Set<String> knownLeaveTypeIds,
                                                 Set<String> knownDepartmentIds) {
        return ApprovalCriteriaMatcher.unknownCriteriaIds(levels, knownLeaveTypeIds, knownDepartmentIds);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Kept for symmetry with {@link ApprovalModule} imports used in tests. */
    static ApprovalModule moduleOf(ApprovalStep step) {
        return step.getModule();
    }
}
