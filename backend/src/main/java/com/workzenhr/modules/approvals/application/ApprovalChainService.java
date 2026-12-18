package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalStep;
import java.util.List;
import java.util.Set;

/**
 * Step/chain aggregate: materialising chains, recording decisions, the
 * approver inbox and the chain timeline, plus the pure chain primitives.
 * Derived from {@code approval-workflow-start.server.ts},
 * {@code approval-workflow-decision.server.ts},
 * {@code approval-workflow-guards.server.ts}, {@code approval-chain.ts},
 * and the {@code inbox} / {@code chain} routes.
 *
 * <p>Implementations should signal rule violations (not found, not current
 * step, already decided, forbidden actor) with
 * {@link com.workzenhr.common.BusinessException}.
 */
public interface ApprovalChainService {

    /** {@code GET /inbox}: my pending steps (pinned to me, or queued to my role), enriched with summaries. */
    InboxResponse listInbox(String tenantId, String userId, String role);

    /**
     * {@code GET /chain}: materialised chain for one entity, ordered by level,
     * with the current step id. Port of {@code getChain} + {@code currentStep}.
     *
     * <p>SEC-02 access rule: approver emails, decision notes and actor emails
     * are only returned to callers who hold {@code approvals:manage} (or the
     * {@code "*"} wildcard) or participate in the chain (their email is an
     * approver/actor, or a PENDING step targets their role). Everyone else
     * gets 403; an entity with no materialised steps returns an empty chain
     * (nothing to disclose).
     */
    ApprovalChainResponse getChain(String tenantId, String entityType, String entityId,
                                   String actorEmail, String actorRole, List<String> permissions);

    /** Materialise the active workflow chain for a new request. Port of {@code startApprovalChain}. */
    StartChainResult startApprovalChain(StartChainInput input);

    /** Record a decision on the current step. Port of {@code recordStepDecision}. */
    RecordStepDecisionResult recordStepDecision(RecordStepDecisionInput input);

    /** Parse stored levels JSON defensively; malformed config degrades to an empty list. Port of {@code parseLevels}. */
    List<ApprovalWorkflowLevel> parseLevels(String levelsJson);

    /** Validate/normalise an incoming level list from the workflow editor. Port of {@code normalizeLevels}. */
    NormalizeLevelsResult normalizeLevels(List<ApprovalWorkflowLevel> levels);

    /** True when a level's optional criteria match this request. Port of {@code levelMatches}. */
    boolean levelMatches(ApprovalWorkflowLevel level, ApprovalContext context);

    /** The step currently awaiting a decision (lowest pending level); null when none. Port of {@code currentStep}. */
    ApprovalStep currentStep(List<ApprovalStep> steps);

    /** True when this user may decide the given step. Port of {@code actorCanAct}. */
    boolean actorCanAct(ApprovalStep step, String userId, String role);

    /** Chain notification recipients minus the requester. Port of {@code excludeRequesterFromRecipients}. */
    List<String> excludeRequesterFromRecipients(List<String> recipientIds, String requesterUserId);

    /** True when a pinned approver resolved to the requester themself. Port of {@code isSelfAssignedApprover}. */
    boolean isSelfAssignedApprover(String approverUserId, String requesterUserId);

    /**
     * True when a ROLE-queue step currently has nobody eligible to act.
     * Port of {@code hasNoEligibleRoleApprovers}.
     */
    boolean hasNoEligibleRoleApprovers(ApprovalStep step, List<String> recipientIds, String requesterUserId);

    /** Criteria leave-type/department ids not in the known set. Port of {@code unknownCriteriaIds}. */
    UnknownCriteriaIds unknownCriteriaIds(
            List<ApprovalWorkflowLevel> levels, Set<String> knownLeaveTypeIds, Set<String> knownDepartmentIds);
}
