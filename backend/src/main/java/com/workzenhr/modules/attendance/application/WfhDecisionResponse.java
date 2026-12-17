package com.workzenhr.modules.attendance.application;

/** Decision payload: {@code { request, pendingApproval, nextLevel }}. */
public record WfhDecisionResponse(WfhRequestDTO request, Boolean pendingApproval, Integer nextLevel) {
}
