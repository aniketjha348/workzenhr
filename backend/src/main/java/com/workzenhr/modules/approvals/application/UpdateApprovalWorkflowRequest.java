package com.workzenhr.modules.approvals.application;

import java.util.List;

/**
 * Body of {@code PATCH /workflows/{id}} ({@code ApprovalWorkflowPatchSchema}).
 * All fields optional; {@code null} means "leave unchanged" (PATCH semantics,
 * {@code description} may additionally be cleared by the implementation when
 * the TS key is present-but-null — see porting notes in docs/modules/approvals.md).
 */
public record UpdateApprovalWorkflowRequest(
        String name,
        String description,
        List<ApprovalWorkflowLevel> levels,
        Boolean isActive) {
}
