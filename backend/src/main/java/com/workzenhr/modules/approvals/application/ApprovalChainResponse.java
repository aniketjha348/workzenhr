package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Payload of {@code GET /chain}: ordered steps plus the current step id (nullable). */
public record ApprovalChainResponse(List<ApprovalChainStep> steps, String currentStepId) {
}
