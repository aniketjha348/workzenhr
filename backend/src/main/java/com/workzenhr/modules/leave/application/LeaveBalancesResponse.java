package com.workzenhr.modules.leave.application;

import java.util.List;

/** GET /api/v1/tenant/leave/balances payload: {@code { rows, year }}. */
public record LeaveBalancesResponse(List<LeaveBalanceDTO> rows, Integer year) {
}
