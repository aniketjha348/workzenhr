package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import java.util.List;

/**
 * Pure chain guards (current step, actor ownership, requester exclusion),
 * extracted verbatim from {@code ApprovalChainServiceImpl}. Stateless.
 */
final class ApprovalChainGuards {

    private ApprovalChainGuards() {
    }

    /** The step currently awaiting a decision (first PENDING); null when none. */
    static ApprovalStep currentStep(List<ApprovalStep> steps) {
        if (steps == null) {
            return null;
        }
        return steps.stream()
                .filter(step -> step.getStatus() == ApprovalStepStatus.PENDING)
                .findFirst()
                .orElse(null);
    }

    /** True when this user may decide the given step (pinned user wins over role queue). */
    static boolean actorCanAct(ApprovalStep step, String userId, String role) {
        if (step == null) {
            return false;
        }
        if (step.getApproverUserId() != null && !step.getApproverUserId().isBlank()) {
            return step.getApproverUserId().equals(userId);
        }
        if (step.getApproverRole() != null && !step.getApproverRole().isBlank()) {
            return step.getApproverRole().equals(role);
        }
        return false;
    }

    /** Chain notification recipients minus the requester. */
    static List<String> excludeRequesterFromRecipients(List<String> recipientIds, String requesterUserId) {
        if (recipientIds == null) {
            return List.of();
        }
        return recipientIds.stream()
                .filter(id -> requesterUserId == null || !requesterUserId.equals(id))
                .toList();
    }

    /** True when a pinned approver resolved to the requester themself. */
    static boolean isSelfAssignedApprover(String approverUserId, String requesterUserId) {
        return approverUserId != null && approverUserId.equals(requesterUserId);
    }

    /** True when a ROLE-queue step currently has nobody eligible to act. */
    static boolean hasNoEligibleRoleApprovers(ApprovalStep step, List<String> recipientIds,
                                              String requesterUserId) {
        if (step == null || step.getApproverRole() == null) {
            return false;
        }
        return excludeRequesterFromRecipients(recipientIds, requesterUserId).isEmpty();
    }
}
