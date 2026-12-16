package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import com.workzenhr.modules.approvals.domain.ApproverType;
import java.time.LocalDateTime;

/** One step in the {@code GET /chain} timeline payload. */
public record ApprovalChainStep(
        String id,
        Integer level,
        ApproverType approverType,
        String approverRole,
        String approverEmail,
        ApprovalStepStatus status,
        String note,
        String actedByEmail,
        LocalDateTime actedAt) {
}
