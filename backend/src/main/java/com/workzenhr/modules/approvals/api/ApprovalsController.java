package com.workzenhr.modules.approvals.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.approvals.application.ApprovalChainResponse;
import com.workzenhr.modules.approvals.application.ApprovalChainService;
import com.workzenhr.modules.approvals.application.ApprovalDelegationDeleteResponse;
import com.workzenhr.modules.approvals.application.ApprovalDelegationListResponse;
import com.workzenhr.modules.approvals.application.ApprovalDelegationOptions;
import com.workzenhr.modules.approvals.application.ApprovalDelegationRow;
import com.workzenhr.modules.approvals.application.ApprovalDelegationService;
import com.workzenhr.modules.approvals.application.ApprovalWorkflowCreatedResponse;
import com.workzenhr.modules.approvals.application.ApprovalWorkflowDeleteResponse;
import com.workzenhr.modules.approvals.application.ApprovalWorkflowListResponse;
import com.workzenhr.modules.approvals.application.ApprovalWorkflowService;
import com.workzenhr.modules.approvals.application.ApprovalWorkflowUpdatedResponse;
import com.workzenhr.modules.approvals.application.ApproverOptions;
import com.workzenhr.modules.approvals.application.CreateApprovalDelegationRequest;
import com.workzenhr.modules.approvals.application.CreateApprovalWorkflowRequest;
import com.workzenhr.modules.approvals.application.InboxResponse;
import com.workzenhr.modules.approvals.application.UpdateApprovalWorkflowRequest;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST surface for the approvals module. Paths mirror the real frontend
 * calls under {@code /api/v1/tenant/approvals} (see docs/modules/approvals.md).
 *
 * <p>Tenant, actor email/role and the inbox user now come from the
 * authenticated session (master prompt §5.1/§8) — the {@code X-Tenant-Id} /
 * {@code X-Actor-*} / {@code X-User-*} headers are gone. Workflow and approver
 * management requires {@code approvals:manage}; the inbox and chain reads are
 * available to any signed-in tenant user, with the service filtering by role.
 */
@RestController
@RequestMapping("/api/v1/tenant/approvals")
public class ApprovalsController {

    private static final String MANAGE = "approvals:manage";

    private final ApprovalWorkflowService approvalWorkflowService;
    private final ApprovalChainService approvalChainService;
    private final ApprovalDelegationService approvalDelegationService;
    private final CurrentUserProvider currentUserProvider;

    public ApprovalsController(
            ApprovalWorkflowService approvalWorkflowService,
            ApprovalChainService approvalChainService,
            ApprovalDelegationService approvalDelegationService,
            CurrentUserProvider currentUserProvider) {
        this.approvalWorkflowService = approvalWorkflowService;
        this.approvalChainService = approvalChainService;
        this.approvalDelegationService = approvalDelegationService;
        this.currentUserProvider = currentUserProvider;
    }

    /** TS route: {@code approvals/workflows/route.ts} GET. */
    @GetMapping("/workflows")
    public ApiResponse<ApprovalWorkflowListResponse> listWorkflows() {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(approvalWorkflowService.listWorkflows(actor.tenantId()));
    }

    /** TS route: {@code approvals/workflows/route.ts} POST (201). */
    @PostMapping("/workflows")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApprovalWorkflowCreatedResponse> createWorkflow(
            @RequestBody CreateApprovalWorkflowRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(approvalWorkflowService.createWorkflow(
                actor.tenantId(), request, actor.email(), actor.role()));
    }

    /** TS route: {@code approvals/workflows/[id]/route.ts} PATCH. */
    @PatchMapping("/workflows/{id}")
    public ApiResponse<ApprovalWorkflowUpdatedResponse> updateWorkflow(
            @PathVariable("id") String id,
            @RequestBody UpdateApprovalWorkflowRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(approvalWorkflowService.updateWorkflow(
                actor.tenantId(), id, request, actor.email(), actor.role()));
    }

    /** TS route: {@code approvals/workflows/[id]/route.ts} DELETE. */
    @DeleteMapping("/workflows/{id}")
    public ApiResponse<ApprovalWorkflowDeleteResponse> deleteWorkflow(@PathVariable("id") String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(approvalWorkflowService.deleteWorkflow(
                actor.tenantId(), id, actor.email(), actor.role()));
    }

    /** TS route: {@code approvals/approvers/route.ts} GET. */
    @GetMapping("/approvers")
    public ApiResponse<ApproverOptions> listApprovers() {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(approvalWorkflowService.listApprovers(actor.tenantId()));
    }

    /** TS route: {@code approvals/inbox/route.ts} GET. */
    @GetMapping("/inbox")
    public ApiResponse<InboxResponse> listInbox() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(approvalChainService.listInbox(
                actor.tenantId(), actor.userId(), actor.role()));
    }

    /** TS route: {@code approvals/chain/route.ts} GET. */
    @GetMapping("/chain")
    public ApiResponse<ApprovalChainResponse> getChain(
            @RequestParam("entityType") String entityType,
            @RequestParam("entityId") String entityId) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(approvalChainService.getChain(
                actor.tenantId(), entityType, entityId,
                actor.email(), actor.role(), actor.permissions()));
    }

    // ---------------------------------------------------------------- delegation

    /** My outgoing + incoming out-of-office handovers. */
    @GetMapping("/delegations")
    public ApiResponse<ApprovalDelegationListResponse> listDelegations() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(approvalDelegationService.listDelegations(actor.tenantId(), actor.userId()));
    }

    /** Delegate picker users (self excluded) + module scopes. */
    @GetMapping("/delegations/options")
    public ApiResponse<ApprovalDelegationOptions> delegationOptions() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(approvalDelegationService.delegationOptions(actor.tenantId(), actor.userId()));
    }

    /** Hand my approval decisions to a delegate for a bounded window. */
    @PostMapping("/delegations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApprovalDelegationRow> createDelegation(
            @RequestBody CreateApprovalDelegationRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(approvalDelegationService.createDelegation(
                actor.tenantId(), actor.userId(), actor.email(), request));
    }

    /** Revoke one of my handovers (soft stamp, idempotent). */
    @DeleteMapping("/delegations/{id}")
    public ApiResponse<ApprovalDelegationDeleteResponse> revokeDelegation(@PathVariable("id") String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(approvalDelegationService.revokeDelegation(actor.tenantId(), id, actor.userId()));
    }
}
