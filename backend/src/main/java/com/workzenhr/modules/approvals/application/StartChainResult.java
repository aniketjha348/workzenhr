package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalStep;
import java.util.List;

/** Result of {@code startApprovalChain}: whether a chain started, its workflow id, and the steps. */
public record StartChainResult(boolean started, String workflowId, List<ApprovalStep> steps) {
}
