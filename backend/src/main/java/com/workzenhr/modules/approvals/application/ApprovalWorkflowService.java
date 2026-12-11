package com.workzenhr.modules.approvals.application;

import java.util.List;

/**
 * Workflow-definition aggregate: CRUD for {@code ApprovalWorkflow} rows plus
 * the save-time resolvability checks. Derived from the TS routes
 * ({@code workflows}, {@code workflows/[id]}, {@code approvers}),
 * {@code approval.repository.server.ts}, {@code approval-workflow-validation.server.ts}
 * and {@code approval-workflow-start.server.ts#resolveApprover}.
 *
 * <p>Permission ({@code approvals:manage}) and maintenance-mode checks from
 * the TS routes are NOT done here — they belong to the auth/session layer
 * (see docs/modules/approvals.md, cross-module TODOs). Implementations should
 * signal rule violations with
 * {@link com.workzenhr.common.BusinessException}.
 */
public interface ApprovalWorkflowService {

    /** {@code GET /workflows}: tenant workflows (soft-delete excluded) plus the module catalogue. */
    ApprovalWorkflowListResponse listWorkflows(String tenantId);

    /** {@code POST /workflows} (HTTP 201). Rejects modules not wired yet, invalid levels, unresolvable approvers. */
    ApprovalWorkflowCreatedResponse createWorkflow(
            String tenantId, CreateApprovalWorkflowRequest request, String actorEmail, String actorRole);

    /** {@code PATCH /workflows/{id}}. */
    ApprovalWorkflowUpdatedResponse updateWorkflow(
            String tenantId, String workflowId, UpdateApprovalWorkflowRequest request,
            String actorEmail, String actorRole);

    /** {@code DELETE /workflows/{id}}: soft delete. */
    ApprovalWorkflowDeleteResponse deleteWorkflow(
            String tenantId, String workflowId, String actorEmail, String actorRole);

    /** {@code GET /approvers}: active workspace users plus the default role catalogue. */
    ApproverOptions listApprovers(String tenantId);

    /**
     * Save-time validation that configured approvers exist (active USER levels,
     * known ROLE levels, existing criteria leave-type/department ids).
     * Port of {@code assertLevelsResolvable}.
     */
    void assertLevelsResolvable(String tenantId, List<ApprovalWorkflowLevel> levels);

    /** Resolve who should approve a level, honouring manager depth. Port of {@code resolveApprover}; may return null. */
    ResolvedApprover resolveApprover(String tenantId, String employeeId, ApprovalWorkflowLevel level);

    /**
     * Every approver a level resolves to, in a stable order. For a
     * sequential level this is at most one entry; for a parallel level it is
     * the user id (USER), the manager at that depth (MANAGER), or every
     * holder of the role (ROLE). Never {@code null}.
     */
    List<ResolvedApprover> resolveApprovers(String tenantId, String employeeId, ApprovalWorkflowLevel level);

    /** Ids of active workspace users holding a default role. Port of {@code roleHolderIds}. */
    List<String> roleHolderIds(String tenantId, String role);
}
