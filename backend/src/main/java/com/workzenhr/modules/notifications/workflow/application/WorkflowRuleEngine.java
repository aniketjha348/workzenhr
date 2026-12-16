package com.workzenhr.modules.notifications.workflow.application;

/**
 * Synchronous workflow-rule evaluator (V23, notifications-owned; unchanged
 * core reused by the V26 async worker).
 *
 * <p>Loads the tenant's enabled rules for one event type, matches their
 * conditions against the flat payload, dispatches actions
 * (EMAIL via {@code MailPort}, WEBHOOK via {@code WebhookOutboxPort}, NOTIFY
 * via the in-module notification delivery paths, FIELD_UPDATE via the
 * foundation {@code EmployeeFieldUpdatePort}) and persists one
 * {@code workflow_execution} row per matched rule plus one per malformed
 * rule skipped, stamping the rule's current {@code version_no} (V26).
 * Production producers no longer call this directly: since V26
 * {@code WorkflowTriggerPort.fire()} only enqueues a
 * {@code workflow_event_queue} row, and the {@code workflow-evaluate}
 * worker drains rows through this interface. The interface is the
 * in-module contract the drain service delegates to (same shape as webhook
 * enqueue vs {@code WebhookOutboxPort}).
 *
 * <p>Semantics (see {@code WorkflowRuleEngineImpl}): runs in the caller's
 * transaction (the worker's per-tenant drain batch); per-rule and
 * per-action failures are isolated and recorded, never thrown for rule
 * problems; blank tenant/event/payload or a non-object/malformed payload is
 * a no-op returning an empty result.
 */
public interface WorkflowRuleEngine {

    /**
     * Evaluates every enabled, live rule of {@code tenantId} registered for
     * {@code eventType} against the flat JSON object {@code payloadJson}.
     */
    WorkflowEvaluationResult evaluate(String tenantId, String eventType, String payloadJson);
}
