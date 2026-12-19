package com.workzenhr.modules.approvals.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.domain.ApprovalDelegation;
import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import com.workzenhr.modules.approvals.domain.ApprovalWorkflow;
import com.workzenhr.modules.approvals.infrastructure.ApprovalStepRepository;
import com.workzenhr.modules.approvals.infrastructure.ApprovalWorkflowRepository;
import com.workzenhr.platform.tenant.CorrectionApprovalSummaryPort;
import com.workzenhr.platform.tenant.EmployeeProfileApprovalSummaryPort;
import com.workzenhr.platform.tenant.ExpenseApprovalSummaryPort;
import com.workzenhr.platform.tenant.LeaveApprovalSummaryPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.WfhApprovalSummaryPort;
import org.springframework.beans.factory.ObjectProvider;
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
    private final ObjectProvider<LeaveApprovalSummaryPort> leaveSummaries; // null/empty = generic row text
    private final ObjectProvider<ExpenseApprovalSummaryPort> expenseSummaries; // null/empty = generic row text
    private final ObjectProvider<CorrectionApprovalSummaryPort> correctionSummaries; // null/empty = generic row text
    private final ObjectProvider<WfhApprovalSummaryPort> wfhSummaries; // null/empty = generic row text
    private final ObjectProvider<EmployeeProfileApprovalSummaryPort> profileSummaries; // null/empty = generic row text

    /**
     * Optional delegation support (issue #111). Setter injection keeps the
     * pre-delegation constructors (and their unit tests) source-compatible;
     * absent means no delegated rows and no delegate authorisation.
     */
    private ApprovalDelegationService delegationService;

    /** Legacy/unit-test constructor: no audit sink wired. */
    public ApprovalChainServiceImpl(ApprovalStepRepository stepRepository,
                                    ApprovalWorkflowRepository workflowRepository,
                                    ApprovalWorkflowService workflowService,
                                    ObjectMapper objectMapper) {
        this(stepRepository, workflowRepository, workflowService, objectMapper, null, null, null, null);
    }

    @Autowired
    public ApprovalChainServiceImpl(ApprovalStepRepository stepRepository,
                                    ApprovalWorkflowRepository workflowRepository,
                                    ApprovalWorkflowService workflowService,
                                    ObjectMapper objectMapper,
                                    TenantAuditPort tenantAuditPort,
                                    ObjectProvider<LeaveApprovalSummaryPort> leaveSummaries,
                                    ObjectProvider<ExpenseApprovalSummaryPort> expenseSummaries,
                                    ObjectProvider<CorrectionApprovalSummaryPort> correctionSummaries,
                                    ObjectProvider<WfhApprovalSummaryPort> wfhSummaries,
                                    ObjectProvider<EmployeeProfileApprovalSummaryPort> profileSummaries) {
        this.stepRepository = stepRepository;
        this.workflowRepository = workflowRepository;
        this.workflowService = workflowService;
        this.objectMapper = objectMapper;
        this.tenantAuditPort = tenantAuditPort;
        this.leaveSummaries = leaveSummaries;
        this.expenseSummaries = expenseSummaries;
        this.correctionSummaries = correctionSummaries;
        this.wfhSummaries = wfhSummaries;
        this.profileSummaries = profileSummaries;
    }

    @Autowired(required = false)
    public void setDelegationService(ApprovalDelegationService delegationService) {
        this.delegationService = delegationService;
    }

    /** Pre-WFH construction (existing tests): no WFH/profile inbox summary provider. */
    public ApprovalChainServiceImpl(ApprovalStepRepository stepRepository,
                                    ApprovalWorkflowRepository workflowRepository,
                                    ApprovalWorkflowService workflowService,
                                    ObjectMapper objectMapper,
                                    TenantAuditPort tenantAuditPort,
                                    ObjectProvider<LeaveApprovalSummaryPort> leaveSummaries,
                                    ObjectProvider<ExpenseApprovalSummaryPort> expenseSummaries,
                                    ObjectProvider<CorrectionApprovalSummaryPort> correctionSummaries) {
        this(stepRepository, workflowRepository, workflowService, objectMapper, tenantAuditPort,
                leaveSummaries, expenseSummaries, correctionSummaries, null, null);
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
        LocalDateTime now = LocalDateTime.now();
        List<ApprovalDelegation> incoming = delegationService == null
                ? List.of() : delegationService.activeIncoming(tenantId, userId, now);
        List<ApprovalDelegation> outgoing = delegationService == null
                ? List.of() : delegationService.activeOutgoing(tenantId, userId, now);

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
        // Steps handed to me by an active delegation. The step keeps its
        // original approver; the row says whose queue is being covered so the
        // delegate is never silently impersonating them.
        Map<String, String> delegatedFrom = new LinkedHashMap<>();
        for (ApprovalDelegation delegation : incoming) {
            if (delegation.getDelegatorUserId() == null || delegation.getDelegatorUserId().isBlank()) {
                continue;
            }
            for (ApprovalStep step : stepRepository.findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
                    tenantId, ApprovalStepStatus.PENDING, delegation.getDelegatorUserId())) {
                if (delegation.coversModule(step.getModule())) {
                    byId.putIfAbsent(step.getId(), step);
                    delegatedFrom.putIfAbsent(step.getId(),
                            delegation.getDelegatorEmail() == null
                                    ? delegation.getDelegatorUserId() : delegation.getDelegatorEmail());
                }
            }
        }
        // Only the level that is actually actionable now: a later level's
        // approver is not owed a decision until this one is settled (the engine
        // rejects out-of-order decisions with 409), so listing it would be a
        // dead button. Parallel siblings at the same level all stay.
        Map<String, List<ApprovalStep>> chains = new LinkedHashMap<>();
        List<InboxRow> rows = byId.values().stream()
                .filter(step -> isActionableNow(tenantId, step, chains))
                .map(step -> toInboxRow(step, delegatedFrom.get(step.getId())))
                .toList();
        return new InboxResponse(rows,
                incoming.stream().map(this::toInboxDelegation).toList(),
                outgoing.stream().map(this::toInboxDelegation).toList());
    }

    private InboxDelegation toInboxDelegation(ApprovalDelegation delegation) {
        return new InboxDelegation(
                delegation.getId(),
                delegation.getDelegatorEmail(),
                delegation.getDelegateEmail(),
                delegation.getModule(),
                ApprovalModuleLabels.ofName(delegation.getModule()),
                delegation.getNote(),
                delegation.getStartsAt(),
                delegation.getEndsAt());
    }

    private boolean isActionableNow(String tenantId, ApprovalStep step,
                                    Map<String, List<ApprovalStep>> chains) {
        String key = step.getEntityType() + "|" + step.getEntityId();
        List<ApprovalStep> chain = chains.computeIfAbsent(key, ignored ->
                stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                        tenantId, step.getEntityType(), step.getEntityId()));
        Integer lowestPending = chain.stream()
                .filter(candidate -> candidate.getStatus() == ApprovalStepStatus.PENDING)
                .map(ApprovalStep::getLevel)
                .filter(java.util.Objects::nonNull)
                .min(Integer::compareTo)
                .orElse(null);
        return lowestPending != null && lowestPending.equals(step.getLevel());
    }

    /**
     * One inbox line. Modules that expose a summary port get a readable title
     * ("Asha Rao · Casual Leave") and detail; everything else keeps the
     * documented generic fallback rather than showing a bare entity id.
     */
    private InboxRow toInboxRow(ApprovalStep step, String delegatedFromEmail) {
        String entityType = step.getEntityType() == null ? "" : step.getEntityType();
        if ("LEAVE_REQUEST".equals(entityType)) {
            LeaveApprovalSummaryPort.LeaveApprovalSummary summary = summaryOf(step);
            if (summary != null) {
                String title = joinDot(summary.employeeName(), summary.leaveTypeName(), "Leave request");
                String detail = (summary.startDate() == null ? "" : summary.startDate())
                        + (summary.endDate() == null || summary.endDate().equals(summary.startDate())
                            ? "" : " – " + summary.endDate())
                        + (summary.days() == null ? "" : " · " + summary.days() + " day"
                            + ("1".equals(summary.days()) ? "" : "s"))
                        + " · Level " + step.getLevel();
                return new InboxRow(step.getId(), step.getModule(), entityType, step.getEntityId(),
                        step.getLevel(), step.getCreatedAt(), title, detail,
                        "/app/leave?request=" + step.getEntityId(), delegatedFromEmail);
            }
        }
        if ("EXPENSE_CLAIM".equals(entityType)) {
            ExpenseApprovalSummaryPort.ExpenseApprovalSummary summary = expenseSummaryOf(step);
            if (summary != null) {
                String title = joinDot(summary.employeeName(), summary.title(), "Expense claim");
                String detail = (summary.category() == null ? "" : summary.category())
                        + (summary.amount() == null ? "" : " · " + summary.amount())
                        + (summary.expenseDate() == null ? "" : " · " + summary.expenseDate())
                        + " · Level " + step.getLevel();
                return new InboxRow(step.getId(), step.getModule(), entityType, step.getEntityId(),
                        step.getLevel(), step.getCreatedAt(), title, detail,
                        "/app/expenses?claim=" + step.getEntityId(), delegatedFromEmail);
            }
        }
        if ("WFH_REQUEST".equals(entityType)) {
            WfhApprovalSummaryPort.WfhApprovalSummary summary = wfhSummaryOf(step);
            if (summary != null) {
                String title = joinDot(summary.employeeName(), "Work from home", "Work from home request");
                String range = summary.startDate() == null ? ""
                        : summary.startDate().equals(summary.endDate())
                            ? String.valueOf(summary.startDate())
                            : summary.startDate() + " \u2013 " + summary.endDate();
                String detail = range
                        + (summary.halfDay() ? " \u00b7 half day" : "")
                        + (summary.days() == null ? "" : " \u00b7 "
                            + summary.days().stripTrailingZeros().toPlainString() + " day"
                            + (java.math.BigDecimal.ONE.compareTo(summary.days()) == 0 ? "" : "s"))
                        + " \u00b7 Level " + step.getLevel();
                return new InboxRow(step.getId(), step.getModule(), entityType, step.getEntityId(),
                        step.getLevel(), step.getCreatedAt(), title, detail,
                        "/app/attendance?tab=wfh&request=" + step.getEntityId(), delegatedFromEmail);
            }
        }
        if ("ATTENDANCE_CORRECTION".equals(entityType)) {
            CorrectionApprovalSummaryPort.CorrectionApprovalSummary summary = correctionSummaryOf(step);
            if (summary != null) {
                String title = joinDot(summary.employeeName(), "Attendance correction", "Attendance correction");
                String punches = (summary.requestedIn() == null ? "" : "in " + summary.requestedIn())
                        + (summary.requestedOut() == null ? ""
                            : (summary.requestedIn() == null ? "" : " · ") + "out " + summary.requestedOut());
                String detail = (summary.date() == null ? "" : summary.date())
                        + (punches.isEmpty() ? "" : " · " + punches)
                        + " · Level " + step.getLevel();
                return new InboxRow(step.getId(), step.getModule(), entityType, step.getEntityId(),
                        step.getLevel(), step.getCreatedAt(), title, detail,
                        "/app/attendance?tab=corrections", delegatedFromEmail);
            }
        }
        if ("EMPLOYEE_PROFILE_CHANGE_REQUEST".equals(entityType)) {
            EmployeeProfileApprovalSummaryPort.EmployeeProfileApprovalSummary summary = profileSummaryOf(step);
            if (summary != null) {
                String title = joinDot(summary.employeeName(), "Profile change", "Profile change request");
                String detail = (summary.fieldSummary() == null ? "" : summary.fieldSummary())
                        + " · Level " + step.getLevel();
                return new InboxRow(step.getId(), step.getModule(), entityType, step.getEntityId(),
                        step.getLevel(), step.getCreatedAt(), title, detail,
                        "/app/employees/" + summary.employeeId() + "?tab=profile", delegatedFromEmail);
            }
        }
        return new InboxRow(step.getId(), step.getModule(), entityType, step.getEntityId(),
                step.getLevel(), step.getCreatedAt(),
                entityType.replace('_', ' ') + " approval",
                "Level " + step.getLevel(),
                FALLBACK_LINK, delegatedFromEmail);
    }

    private LeaveApprovalSummaryPort.LeaveApprovalSummary summaryOf(ApprovalStep step) {
        if (leaveSummaries == null) {
            return null;
        }
        LeaveApprovalSummaryPort port = leaveSummaries.getIfAvailable();
        if (port == null) {
            return null;
        }
        try {
            return port.summarize(step.getTenantId(), step.getEntityId()).orElse(null);
        } catch (RuntimeException ex) {
            // A summary is decoration: never let it break the inbox.
            return null;
        }
    }

    private ExpenseApprovalSummaryPort.ExpenseApprovalSummary expenseSummaryOf(ApprovalStep step) {
        if (expenseSummaries == null) {
            return null;
        }
        ExpenseApprovalSummaryPort port = expenseSummaries.getIfAvailable();
        if (port == null) {
            return null;
        }
        try {
            return port.summarize(step.getTenantId(), step.getEntityId()).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private CorrectionApprovalSummaryPort.CorrectionApprovalSummary correctionSummaryOf(ApprovalStep step) {
        if (correctionSummaries == null) {
            return null;
        }
        CorrectionApprovalSummaryPort port = correctionSummaries.getIfAvailable();
        if (port == null) {
            return null;
        }
        try {
            return port.summarize(step.getTenantId(), step.getEntityId()).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private WfhApprovalSummaryPort.WfhApprovalSummary wfhSummaryOf(ApprovalStep step) {
        if (wfhSummaries == null) {
            return null;
        }
        WfhApprovalSummaryPort port = wfhSummaries.getIfAvailable();
        if (port == null) {
            return null;
        }
        try {
            return port.summarize(step.getTenantId(), step.getEntityId()).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private EmployeeProfileApprovalSummaryPort.EmployeeProfileApprovalSummary profileSummaryOf(ApprovalStep step) {
        if (profileSummaries == null) {
            return null;
        }
        EmployeeProfileApprovalSummaryPort port = profileSummaries.getIfAvailable();
        if (port == null) {
            return null;
        }
        try {
            return port.summarize(step.getTenantId(), step.getEntityId()).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String joinDot(String first, String second, String fallback) {
        StringBuilder out = new StringBuilder();
        if (first != null && !first.isBlank()) {
            out.append(first.trim());
        }
        if (second != null && !second.isBlank()) {
            if (out.length() > 0) {
                out.append(" · ");
            }
            out.append(second.trim());
        }
        return out.length() == 0 ? fallback : out.toString();
    }

    @Override
    public ApprovalChainResponse getChain(String tenantId, String entityType, String entityId,
                                          String actorEmail, String actorRole, List<String> permissions) {
        List<ApprovalStep> steps = stepRepository
                .findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(tenantId, entityType, entityId);
        boolean manage = permissions != null
                && (permissions.contains("*") || permissions.contains("approvals:manage"));
        if (!manage && !steps.isEmpty() && !isChainParticipant(steps, actorEmail, actorRole)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You do not have access to this approval chain.");
        }
        ApprovalStep current = currentStep(steps);
        List<ApprovalChainStep> mapped = steps.stream()
                .map(step -> new ApprovalChainStep(
                        step.getId(), step.getLevel(), step.getApproverType(), step.getApproverRole(),
                        step.getApproverEmail(), step.getStatus(), step.getNote(),
                        step.getActedByEmail(), step.getActedAt()))
                .toList();
        return new ApprovalChainResponse(mapped, current == null ? null : current.getId());
    }

    /**
     * True when the caller is part of the chain: a named approver or actor, or
     * the holder of a role a PENDING step targets. Null-safe and
     * case-insensitive for emails/roles.
     */
    private static boolean isChainParticipant(
            List<ApprovalStep> steps, String actorEmail, String actorRole) {
        for (ApprovalStep step : steps) {
            if (step == null) {
                continue;
            }
            if (sameIgnoreCase(step.getApproverEmail(), actorEmail)
                    || sameIgnoreCase(step.getActedByEmail(), actorEmail)) {
                return true;
            }
            if (step.getStatus() == ApprovalStepStatus.PENDING
                    && sameIgnoreCase(step.getApproverRole(), actorRole)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameIgnoreCase(String left, String right) {
        return left != null && right != null && left.trim().equalsIgnoreCase(right.trim());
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
        boolean delegated = step.getApproverUserId() != null
                && delegationService != null
                && delegationService.canActFor(input.tenantId(), step.getApproverUserId(),
                        input.actorUserId(), step.getModule(), LocalDateTime.now());
        if (!actorCanAct(step, input.actorUserId(), input.actorRole()) && !delegated) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "This approval step is assigned to someone else.");
        }
        if (step.getStatus() != ApprovalStepStatus.PENDING) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409, "This approval step is already decided.");
        }
        if (input.action() == ApprovalDecisionAction.REJECT && trimToNull(input.note()) == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "A rejection reason is required.");
        }
        // A parallel level opens only once the previous level is fully decided;
        // a member must not be able to out-run the earlier approvers.
        List<ApprovalStep> chain = stepRepository.findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
                input.tenantId(), step.getEntityType(), step.getEntityId());
        if (!ApprovalLevelEvaluator.earlierLevelsSettled(chain, step.getLevel())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "An earlier approval level is still pending.");
        }

        ApprovalStepStatus newStatus = input.action() == ApprovalDecisionAction.APPROVE
                ? ApprovalStepStatus.APPROVED
                : ApprovalStepStatus.REJECTED;
        LocalDateTime actedAt = LocalDateTime.now();
        // APPROVAL-01: claim the PENDING step atomically; a concurrent
        // decision that already moved it loses here with 409 instead of
        // overwriting the winner (e.g. approval racing a rejection).
        int claimed = stepRepository.claimDecision(step.getId(), input.tenantId(),
                ApprovalStepStatus.PENDING, newStatus, trimToNull(input.note()),
                trimToNull(input.actorEmail()), actedAt);
        if (claimed != 1) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409, "This approval step is already decided.");
        }
        step.setStatus(newStatus);
        step.setNote(trimToNull(input.note()));
        step.setActedByEmail(trimToNull(input.actorEmail()));
        step.setActedAt(actedAt);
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
