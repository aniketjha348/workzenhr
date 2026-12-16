package com.workzenhr.platform.tenant;

/**
 * Foundation producer port for the workflow trigger engine (V23), so business
 * modules (leave, payroll, employees, ...) can fire domain events into
 * tenant-configured workflow rules without importing the notifications module
 * (ArchUnit: business-to-business imports forbidden; rules, evaluation and
 * action dispatch are notifications-owned). The adapter lives in
 * {@code modules/notifications/workflow/infrastructure} and delegates to the
 * workflow rule engine.
 *
 * <p>This is a NEW layer next to, not instead of, the existing machinery:
 * approval chains ({@code modules.approvals}) still own multi-step decisions,
 * and {@link WebhookOutboxPort} still owns direct webhook fan-out. Workflow
 * rules are the conditional side-effect layer in between (match the payload,
 * then email / webhook / in-app-notify / employee field update).
 *
 * <p>Contract (async since V26 — this CHANGES the V23 synchronous
 * semantics; the signature is unchanged so existing producer call sites
 * keep working unmodified):
 * <ul>
 *   <li>{@code payloadJson} is a pre-built, flat JSON object string supplied
 *       by the producer (ids/status/dates only — never salary/bank/PAN, same
 *       discipline as the webhook producers). Conditions compare its flat
 *       string/number/boolean fields only.</li>
 *   <li><b>Async enqueue only.</b> Called inside the producer's tenant
 *       transaction, {@code fire} now does exactly one thing: INSERT one
 *       {@code workflow_event_queue} row (status PENDING) in that same
 *       transaction and return immediately — no rule is matched and no
 *       action runs here. The row commits or rolls back atomically with
 *       the business change (transactional-outbox pattern, like webhook
 *       enqueue), so a producer rollback still discards the event and a
 *       producer commit guarantees the event is durable. Evaluation
 *       happens later in the {@code workflow-evaluate} worker job (daily
 *       ops; queue-row draining, oldest first), which marks the row
 *       PROCESSING, runs the unchanged synchronous engine, then DONE —
 *       or retries/FAILED per the queue's attempt cap. SMTP latency and
 *       action failures are therefore no longer borne by the producer
 *       transaction, and rule side effects (EMAIL/WEBHOOK/NOTIFY/
 *       FIELD_UPDATE) no longer roll the producer back on rule problems —
 *       they commit or fail with the worker's transaction instead. The
 *       queue ROW in the database is the durability mechanism; the
 *       producer never depends on the Redis/in-memory job queue being
 *       reachable.</li>
 *   <li><b>Rule problems never fail the producer</b> (unchanged promise,
 *       now structural rather than catch-based for evaluation itself):
 *       malformed rules, non-matching conditions, and per-action failures
 *       surface only on the worker's {@code workflow_execution} /
 *       {@code workflow_event_queue} rows. The adapter still swallows a
 *       {@link RuntimeException} from the enqueue itself and logs it
 *       without the payload, so a broken queue write cannot break the
 *       business write that fired it — with the narrower caveat that if
 *       the queue INSERT's own JPA flush fails, the surrounding
 *       transaction may already be marked rollback-only and a
 *       catch-and-swallow cannot un-mark it (the pre-V26 caveat, now
 *       scoped to a single-row insert instead of full evaluation).</li>
 *   <li>Blank {@code tenantId} / {@code eventType} / {@code payloadJson}
 *       is a documented no-op (no queue row written, no exception): there
 *       is nothing meaningful to match against. A non-blank payload that
 *       is not a JSON object is enqueued as before and quietly drains to
 *       DONE with no executions (the engine's no-op, one hop later); no
 *       execution rows are ever written for it.</li>
 *   <li>Delivery-latency honesty: until the worker's next daily-ops run,
 *       matched-rule side effects are delayed (worst case ~24h on the
 *       current cadence, exactly like webhook delivery). Callers that
 *       need read-your-own-write rule effects must not rely on
 *       {@code fire} any more — that synchronous guarantee ended with
 *       V23.</li>
 * </ul>
 *
 * <p>The port is deliberately dependency-free (plain strings, no module
 * types) so {@code platform.tenant} stays foundation-only.
 */
public interface WorkflowTriggerPort {

    /**
     * Fires one domain event into the tenant's enabled workflow rules for
     * {@code eventType} (same dotted naming as webhook events, e.g.
     * {@code leave.decided}, {@code payroll.run.paid}).
     *
     * @param tenantId    server-derived tenant of the domain event
     * @param eventType   dotted domain event name, e.g. {@code leave.decided}
     * @param payloadJson pre-built flat JSON object payload, stored verbatim
     *                    on execution rows and matched field-by-field
     */
    void fire(String tenantId, String eventType, String payloadJson);
}
