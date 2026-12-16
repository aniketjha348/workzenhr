package com.workzenhr.modules.leave.application;

/**
 * Port of TS services/leave-balance.service.server.ts (interface only).
 * GET /leave/balances?year=&amp;employeeId= - self balances unless
 * leave:read_all (which may target any employee or list everyone);
 * employeeId param is ignored cross-user without read_all.
 * Each row carries the read-time computed carryForward allowance
 * (previous-year leftover, pending excluded, capped by the type's
 * carryForwardCap, compounded over the contiguous prior-year chain,
 * max 10 years back) added into available - never stored.
 */
public interface LeaveBalanceService {

    LeaveBalancesResponse getLeaveBalances(LeaveActorContext ctx, LeaveBalanceQuery query);
}
