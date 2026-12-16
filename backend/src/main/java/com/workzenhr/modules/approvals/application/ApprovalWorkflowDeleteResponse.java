package com.workzenhr.modules.approvals.application;

/** Payload of {@code DELETE /workflows/{id}} (TS shape {@code { deleted: true }}). */
public record ApprovalWorkflowDeleteResponse(boolean deleted) {
}
