package com.workzenhr.modules.notifications.workflow.domain;

/**
 * Lifecycle of one {@code workflow_event_queue} row (V26).
 *
 * <p>{@link #PENDING} is the only state the drain scans for. {@link #PROCESSING}
 * is the transient in-batch claim state (set before the engine runs, replaced
 * by {@link #DONE} or back to {@link #PENDING}/{@link #FAILED} before the batch
 * transaction commits — a crashed batch therefore rolls its rows back to
 * PENDING rather than stranding them PROCESSING). {@link #FAILED} is terminal
 * once the drain's attempt cap is spent.
 */
public enum WorkflowEventQueueStatus {

    /** Enqueued by a producer, not yet (successfully) evaluated. */
    PENDING,

    /** Claimed by the current drain batch; evaluation in flight. */
    PROCESSING,

    /** Engine evaluation completed for this event. */
    DONE,

    /** Attempt budget exhausted; never retried automatically. */
    FAILED
}
