package com.workzenhr.modules.approvals.domain;

/**
 * How the approver for one workflow level is resolved. Mirrors
 * {@code APPROVER_TYPES} in the TypeScript {@code approval-chain.ts}.
 */
public enum ApproverType {
    MANAGER,
    ROLE,
    USER
}
