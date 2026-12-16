package com.workzenhr.modules.approvals.application;

/** Decision an approver records on a step. Mirrors the TS {@code "approve" | "reject"} union. */
public enum ApprovalDecisionAction {
    APPROVE,
    REJECT
}
