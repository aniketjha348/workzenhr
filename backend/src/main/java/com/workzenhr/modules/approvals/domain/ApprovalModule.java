package com.workzenhr.modules.approvals.domain;

/**
 * HR module an approval chain can apply to. Mirrors {@code APPROVAL_MODULES}
 * in the TypeScript {@code approval-chain.ts}; the Prisma column is a plain
 * string holding one of these values.
 */
public enum ApprovalModule {
    LEAVE,
    WFH,
    ATTENDANCE_CORRECTION,
    EXPENSE,
    LETTER,
    EXIT,
    EMPLOYEE_PROFILE
}
