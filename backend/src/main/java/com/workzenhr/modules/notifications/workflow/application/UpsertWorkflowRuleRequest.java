package com.workzenhr.modules.notifications.workflow.application;

/**
 * Create/full-replace input for a workflow rule.
 *
 * <p>{@code conditionsJson} may be null/blank (match-all; on update it clears
 * any previous conditions). {@code actionsJson} is required and must be a
 * non-empty JSON array of {@code EMAIL|WEBHOOK|NOTIFY|FIELD_UPDATE} action objects with
 * {@code ${field}} template params (see {@code WorkflowJsonSupport}).
 * {@code enabled} null means: create → enabled, update → keep current value
 * (use the dedicated enable/disable routes to flip it).
 */
public record UpsertWorkflowRuleRequest(
        String name,
        String eventType,
        String conditionsJson,
        String actionsJson,
        Boolean enabled
) {
}
