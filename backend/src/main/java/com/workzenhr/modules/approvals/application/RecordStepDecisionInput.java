package com.workzenhr.modules.approvals.application;

/**
 * Input to {@code recordStepDecision}. Mirrors the TS decision-service input.
 * The TS optional finalization transaction ({@code tx}) has no typed equivalent
 * here — TODO: the implementation must join the caller's transaction (see docs).
 * {@code note} and {@code requesterUserId} are nullable.
 */
public record RecordStepDecisionInput(
        String tenantId,
        String stepId,
        String actorUserId,
        String actorEmail,
        String actorRole,
        ApprovalDecisionAction action,
        String note,
        String requesterUserId) {
}
