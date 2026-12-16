package com.workzenhr.modules.notifications.workflow.application;

import java.util.List;

/**
 * Admin CRUD for tenant workflow rules + execution audit reads (V23).
 * Every method is tenant-scoped at the service layer (in addition to RLS):
 * a rule of another tenant is indistinguishable from a missing one (404).
 * HTTP gating lives in {@code notifications.api.WorkflowController} on the
 * existing {@code settings:manage} permission (see the controller javadoc
 * for the justification).
 */
public interface WorkflowRuleService {

    /** Live rules of this tenant, newest first. */
    List<WorkflowRuleView> listRules(String tenantId);

    /** Creates a rule after validating name/event/conditions/actions shapes. */
    WorkflowRuleView createRule(String tenantId, String createdBy, UpsertWorkflowRuleRequest request);

    /**
     * Full-replace update (conditions null clears; enabled null keeps the
     * current value). Foreign/soft-deleted ids are 404. Bumps
     * {@code versionNo} only on substantive changes (event/conditions/
     * actions/effective-enabled) — see the impl javadoc.
     */
    WorkflowRuleView updateRule(String tenantId, String ruleId, UpsertWorkflowRuleRequest request);

    /**
     * Idempotent enable/disable flip (a real flip bumps {@code versionNo}).
     * Foreign/soft-deleted ids are 404.
     */
    WorkflowRuleView setEnabled(String tenantId, String ruleId, boolean enabled);

    /**
     * Soft delete: sets deleted_at and disables; the row (and its execution
     * audit trail) is retained. Deleting an already-deleted rule is a 404,
     * indistinguishable from missing/foreign.
     */
    WorkflowRuleView deleteRule(String tenantId, String ruleId);

    /** Recent executions of this tenant, newest first, bounded by {@code limit}. */
    List<WorkflowExecutionView> listExecutions(String tenantId, int limit);

    /**
     * Filtered executions (Wave T4): {@code ruleId} and {@code status} are
     * optional (blank = absent); {@code status} must name a
     * {@code WorkflowExecutionStatus} value or the call is a 400
     * validation error. Tenant-scoped exactly like the unfiltered read —
     * a foreign-tenant rule id simply yields no rows. {@code limit}
     * follows the same default/bounds as {@link #listExecutions(String, int)}.
     */
    List<WorkflowExecutionView> listExecutions(String tenantId, String ruleId, String status, int limit);
}
