package com.workzenhr.modules.notifications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.notifications.workflow.application.UpsertWorkflowRuleRequest;
import com.workzenhr.modules.notifications.workflow.application.WorkflowExecutionView;
import com.workzenhr.modules.notifications.workflow.application.WorkflowRuleService;
import com.workzenhr.modules.notifications.workflow.application.WorkflowRuleView;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Workflow-rule management for the signed-in tenant (Wave R5 foundation).
 * Tenant and actor come from the authenticated session via
 * {@link CurrentUserProvider} (never from the request), mirroring
 * {@link WebhookController}; {@code createdBy} is the session user id.
 *
 * <p><b>Permission decision:</b> every route — reads as well as mutations —
 * requires the existing {@code settings:manage} permission. Workflow rules
 * are tenant-wide automation configuration (they can dispatch email, webhooks
 * and notifications on any domain event), broader than the webhook surface;
 * {@code settings:manage} is the permission that already gates tenant-wide
 * configuration mutation (settings PATCH) and is granted to HR_ADMIN /
 * HR_MANAGER in {@code TenantPermissions} (OWNER's {@code "*"} also passes),
 * so reusing it avoids new role plumbing for this slice while keeping
 * EMPLOYEEs out. {@code notifications:manage_webhooks} was considered and
 * rejected: it is scoped to webhook subscription config (Wave B6), and
 * workflow rules also control email/in-app actions. If workflow config later
 * needs a narrower grant, a dedicated permission constant in
 * {@code TenantPermissions} is the follow-up.
 *
 * <p>Foreign-tenant (and soft-deleted) rule ids are indistinguishable from
 * missing ones (service-layer 404) on update/enable/disable/delete.
 *
 * <p>Rule and execution views carry the V26 version fields additively
 * ({@code versionNo} on rules — bumped on substantive patches;
 * {@code ruleVersionNo} snapshot on executions, null for pre-V26 rows).
 * Evaluation itself is async since V26 (see {@code WorkflowTriggerPort}):
 * this controller only manages rules and reads the audit trail the worker
 * writes.
 */
@RestController
@RequestMapping("/api/v1/tenant/notifications/workflows")
@Validated
public class WorkflowController {

    /** Existing tenant-configuration permission; see class javadoc. */
    private static final String SETTINGS_MANAGE = "settings:manage";

    private final WorkflowRuleService workflowRuleService;
    private final CurrentUserProvider currentUserProvider;

    public WorkflowController(WorkflowRuleService workflowRuleService,
                              CurrentUserProvider currentUserProvider) {
        this.workflowRuleService = workflowRuleService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET — tenant-scoped list of live rules, newest first. */
    @GetMapping
    public ApiResponse<List<WorkflowRuleView>> listRules() {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.listRules(actor.tenantId()));
    }

    /** POST — create a rule; conditions/actions shapes are validated by the service. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkflowRuleView> createRule(@RequestBody UpsertWorkflowRuleRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.createRule(
                actor.tenantId(), actor.userId(), request));
    }

    /** PUT /{id} — full replace (conditions null clears; enabled null keeps current). */
    @PutMapping("/{id}")
    public ApiResponse<WorkflowRuleView> updateRule(@PathVariable String id,
                                                    @RequestBody UpsertWorkflowRuleRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.updateRule(actor.tenantId(), id, request));
    }

    /** POST /{id}/enable — idempotent. */
    @PostMapping("/{id}/enable")
    public ApiResponse<WorkflowRuleView> enableRule(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.setEnabled(actor.tenantId(), id, true));
    }

    /** POST /{id}/disable — idempotent; disabled rules are not evaluated. */
    @PostMapping("/{id}/disable")
    public ApiResponse<WorkflowRuleView> disableRule(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.setEnabled(actor.tenantId(), id, false));
    }

    /** DELETE /{id} — soft delete (row + execution audit retained, rule stops firing). */
    @DeleteMapping("/{id}")
    public ApiResponse<WorkflowRuleView> deleteRule(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.deleteRule(actor.tenantId(), id));
    }

    /**
     * GET /executions?ruleId=&amp;status=&amp;limit= — recent engine audit rows,
     * newest first. {@code ruleId} and {@code status} are optional filters
     * (Wave T4); an unknown {@code status} name is a 400 validation error
     * from the service (never a silently empty page). Tenant always comes
     * from the session.
     */
    @GetMapping("/executions")
    public ApiResponse<List<WorkflowExecutionView>> listExecutions(
            @RequestParam(required = false) String ruleId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @Min(1) @Max(200) Integer limit) {
        CurrentUser actor = currentUserProvider.requireTenantUser(SETTINGS_MANAGE);
        return ApiResponse.ok(workflowRuleService.listExecutions(
                actor.tenantId(), ruleId, status, limit == null ? 0 : limit));
    }
}
