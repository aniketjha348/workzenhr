package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalModule;
import java.time.LocalDateTime;
import java.util.List;

/** Row shape returned by {@code GET /workflows} ({@code WorkflowRow} in types.ts). */
public record WorkflowRow(
        String id,
        ApprovalModule module,
        String moduleLabel,
        String name,
        String description,
        List<ApprovalWorkflowLevel> levels,
        Boolean isActive,
        LocalDateTime createdAt) {
}
