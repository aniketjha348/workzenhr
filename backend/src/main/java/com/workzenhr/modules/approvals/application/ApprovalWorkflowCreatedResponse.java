package com.workzenhr.modules.approvals.application;

/** Payload of {@code POST /workflows} (HTTP 201). TS shape was {@code { workflow: { id } }}; flattened here. */
public record ApprovalWorkflowCreatedResponse(String id) {
}
