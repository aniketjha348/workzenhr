package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalModule;
import java.util.List;

/**
 * Body of {@code POST /workflows} ({@code ApprovalWorkflowCreateSchema}).
 * Validation (name length, 1-5 levels, criteria ranges) is enforced by the
 * service implementation, mirroring the zod validator.
 */
public record CreateApprovalWorkflowRequest(
        ApprovalModule module,
        String name,
        String description,
        List<ApprovalWorkflowLevel> levels,
        Boolean isActive) {
}
