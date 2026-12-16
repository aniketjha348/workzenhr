package com.workzenhr.modules.notifications.workflow.application;

/**
 * Async-evaluation queue behind {@code WorkflowTriggerPort.fire()} (V26):
 * producers {@link #enqueue} one durable row per event inside their own
 * transaction; the {@code workflow-evaluate} worker later {@link #drainTenant}
 *s PENDING rows through the unchanged synchronous
 * {@link WorkflowRuleEngine}. The DB queue row IS the durability (the same
 * decision as the webhook outbox, V12) — neither side depends on the
 * Redis/in-memory job queue carrying any payload.
 */
public interface WorkflowEventQueueService {

    /**
     * Inserts one PENDING queue row for {@code eventType}/{@code payloadJson},
     * joining the caller's transaction when one is active (producer tx:
     * commit/rollback applies to the row atomically, outbox-style). Blank
     * tenant/event/payload is a no-op (the port contract): nothing is
     * written, nothing is thrown for it.
     */
    void enqueue(String tenantId, String eventType, String payloadJson);

    /**
     * Drains up to {@code limit} due (PENDING) rows of one tenant, oldest
     * first, claiming them atomically first: one
     * {@code UPDATE ... FOR UPDATE SKIP LOCKED} flips the batch to
     * PROCESSING and counts each attempt, so two concurrent drains (prompt
     * job vs daily ops, or two replicas) claim disjoint row sets and no row
     * is evaluated twice. Each claimed row is then evaluated by the engine
     * and marked DONE — or, when evaluation throws, put back to PENDING
     * with the error recorded, until the attempt cap (5) makes it terminally
     * FAILED. Rows of another tenant are never evaluated (defence in depth
     * beyond the tenant-scoped claim + RLS). A row whose budget is already
     * spent fails terminally without spending another evaluation.
     */
    WorkflowEventDrainResult drainTenant(String tenantId, int limit);
}
