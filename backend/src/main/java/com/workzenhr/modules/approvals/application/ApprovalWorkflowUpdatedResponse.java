package com.workzenhr.modules.approvals.application;

/** Payload of {@code PATCH /workflows/{id}}. TS shape was {@code { workflow: { id, isActive } }}; flattened here. */
public record ApprovalWorkflowUpdatedResponse(String id, Boolean isActive) {
}
