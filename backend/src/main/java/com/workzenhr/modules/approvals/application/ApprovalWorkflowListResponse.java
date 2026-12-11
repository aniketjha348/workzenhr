package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Payload of {@code GET /workflows}: rows plus the module catalogue. */
public record ApprovalWorkflowListResponse(List<WorkflowRow> rows, List<ModuleOption> modules) {
}
