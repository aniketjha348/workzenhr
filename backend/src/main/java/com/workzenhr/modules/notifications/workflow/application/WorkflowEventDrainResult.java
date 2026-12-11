package com.workzenhr.modules.notifications.workflow.application;

/**
 * Aggregate outcome of one {@link WorkflowEventQueueService#drainTenant} pass.
 *
 * @param attempted rows taken from the due list and processed (evaluated, or
 *                  terminally failed on an already-spent attempt budget);
 *                  foreign-tenant rows leaked by a query are skipped and
 *                  counted nowhere
 * @param done      rows whose engine evaluation completed (now DONE)
 * @param retried   rows whose evaluation threw and that went back to PENDING
 *                  for a later drain (attempt budget not yet spent)
 * @param failed    rows now terminally FAILED (failure on the last allowed
 *                  attempt, or budget already spent before evaluation)
 */
public record WorkflowEventDrainResult(int attempted, int done, int retried, int failed) {

    public static WorkflowEventDrainResult empty() {
        return new WorkflowEventDrainResult(0, 0, 0, 0);
    }
}
