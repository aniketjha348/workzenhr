package com.workzenhr.modules.notifications.workflow.application;

/**
 * Aggregate outcome of one {@link WorkflowRuleEngine#evaluate} pass.
 *
 * @param rulesMatched       enabled rules whose conditions held (including a
 *                           matched rule whose actions then proved malformed)
 * @param executionsPersisted audit rows written (matched rules + malformed skips)
 * @param actionsSucceeded   individual actions that succeeded across matched rules
 * @param actionsFailed      individual actions that failed across matched rules
 * @param malformedSkipped   rules skipped because stored conditions/actions
 *                           JSON was malformed (each also persisted a
 *                           SKIPPED_NO_MATCH row when persistence succeeded)
 */
public record WorkflowEvaluationResult(
        int rulesMatched,
        int executionsPersisted,
        int actionsSucceeded,
        int actionsFailed,
        int malformedSkipped
) {

    public static WorkflowEvaluationResult empty() {
        return new WorkflowEvaluationResult(0, 0, 0, 0, 0);
    }
}
