package com.workzenhr.modules.approvals.application;

/** Payload of {@code DELETE /approvals/delegations/{id}}. */
public record ApprovalDelegationDeleteResponse(String id, boolean revoked) {
}
