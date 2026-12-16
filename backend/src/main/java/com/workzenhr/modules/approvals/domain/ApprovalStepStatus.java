package com.workzenhr.modules.approvals.domain;

/**
 * Lifecycle of one materialised approval step. The Prisma column is a plain
 * string holding one of these values ({@code PENDING} by default).
 */
public enum ApprovalStepStatus {
    PENDING,
    APPROVED,
    REJECTED,
    SKIPPED
}
