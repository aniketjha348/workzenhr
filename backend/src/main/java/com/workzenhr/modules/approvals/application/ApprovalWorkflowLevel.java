package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApproverType;

/**
 * One level of an approval workflow. Unifies the UI {@code WorkflowLevel}
 * (types.ts) and the stored {@code ApprovalLevel} (approval-chain.ts);
 * serialised as JSON inside {@code ApprovalWorkflow.levels}.
 *
 * <p>{@code mode} selects single vs parallel approval for this level. It is
 * absent in workflows stored before parallel approval existed, and
 * {@link #effectiveMode()} treats {@code null} as {@link ApprovalMode#SINGLE}, so
 * existing definition JSON needs no migration.
 */
public record ApprovalWorkflowLevel(
        Integer order,
        ApproverType approverType,
        String approverRole,
        String approverUserId,
        Integer managerDepth,
        String label,
        ApprovalWorkflowLevelCriteria criteria,
        ApprovalMode mode) {

    /** Backwards-compatible construction for the original seven-field shape. */
    public ApprovalWorkflowLevel(Integer order, ApproverType approverType, String approverRole,
                                 String approverUserId, Integer managerDepth, String label,
                                 ApprovalWorkflowLevelCriteria criteria) {
        this(order, approverType, approverRole, approverUserId, managerDepth, label, criteria, null);
    }

    /** Never null; a missing mode is sequential. */
    public ApprovalMode effectiveMode() {
        return ApprovalMode.orDefault(mode);
    }

    /** This level with a different mode (records are immutable). */
    public ApprovalWorkflowLevel withMode(ApprovalMode newMode) {
        return new ApprovalWorkflowLevel(order, approverType, approverRole, approverUserId,
                managerDepth, label, criteria, newMode);
    }
}
