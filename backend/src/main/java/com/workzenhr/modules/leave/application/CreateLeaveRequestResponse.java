package com.workzenhr.modules.leave.application;

/** POST /api/v1/tenant/leave/requests payload (201): {@code { request }}. */
public record CreateLeaveRequestResponse(LeaveRequestDTO request) {
}
