package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalStep;

/** Result of {@code recordStepDecision}; {@code nextStep} is null when the chain is finished. */
public record RecordStepDecisionResult(ChainOutcome outcome, ApprovalStep nextStep) {
}
