package com.workzenhr.modules.notifications.workflow.domain;

/**
 * Outcome of one rule evaluation attempt (V23 {@code workflow_execution.status}).
 *
 * <p>Rows are written ONLY for rules that matched and for malformed rules
 * skipped at evaluation time. A valid rule whose conditions do not match
 * writes no row at all (noise control), so {@link #SKIPPED_NO_MATCH} means
 * "malformed rule skipped", never "conditions were false" — see
 * {@code WorkflowRuleEngineImpl}.
 */
public enum WorkflowExecutionStatus {

    /** Conditions matched but the rule configured zero actions. */
    EVALUATED,

    /** Rule was skipped because its stored conditions/actions JSON is malformed. */
    SKIPPED_NO_MATCH,

    /** Conditions matched and every configured action succeeded. */
    ACTIONS_DONE,

    /** Conditions matched and at least one action failed (others still ran). */
    PARTIAL_FAILURE
}
