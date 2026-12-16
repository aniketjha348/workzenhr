package com.workzenhr.modules.leave.application;

/**
 * PATCH /api/v1/tenant/leave/requests/[id] payload: {@code { request }}
 * normally; on an intermediate approval-chain step TS additionally
 * returns {@code { pendingApproval: true, nextLevel }} (final fields
 * null on the plain shape).
 */
public record LeaveRequestDecisionResponse(
        LeaveRequestDTO request,
        Boolean pendingApproval,
        Integer nextLevel) {
}
