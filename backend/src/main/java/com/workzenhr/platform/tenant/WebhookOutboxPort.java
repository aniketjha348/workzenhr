package com.workzenhr.platform.tenant;

/**
 * Foundation producer port for the webhook outbox (V12), so business modules
 * (leave, payroll, employees, …) can emit domain events to tenant-configured
 * webhook receivers without importing the notifications module (ArchUnit:
 * business-to-business imports forbidden; subscriptions, deliveries and the
 * signing/delivery machinery are notifications-owned). The adapter lives in
 * {@code modules/notifications/webhook/infrastructure} and delegates to the
 * webhook service's {@code enqueue}.
 *
 * <p>Contract (mirrors {@code WebhookService.enqueue} exactly):
 * <ul>
 *   <li>{@code payloadJson} is a pre-built JSON string supplied by the
 *       producer; it is stored and signed/sent byte-for-byte, so producers
 *       must serialize deterministically themselves.</li>
 *   <li>Called inside the producer's tenant transaction: the outbox rows
 *       created here commit or roll back atomically with the business
 *       change (transactional outbox). The adapter performs no work after
 *       commit — delivery is the notifications worker's job.</li>
 *   <li>Blank {@code tenantId} / {@code eventType} / {@code payloadJson}, or
 *       an {@code eventType} that is not a dotted event name, fails with the
 *       service's validation error (400) and rolls the producer transaction
 *       back: a malformed event must never be silently dropped. A valid
 *       event with no ACTIVE subscription for the tenant is a silent no-op
 *       (zero rows created, not an error).</li>
 * </ul>
 *
 * <p>The port is deliberately dependency-free (plain strings, no module
 * types) so {@code platform.tenant} stays foundation-only.
 */
public interface WebhookOutboxPort {

    /**
     * Enqueues one outbox delivery per ACTIVE webhook subscription of
     * {@code tenantId} matching {@code eventType}.
     *
     * @param tenantId    server-derived tenant of the domain event
     * @param eventType   dotted domain event name, e.g. {@code leave.decided},
     *                    {@code payroll.run.paid}, {@code employee.created}
     * @param payloadJson pre-built JSON payload, stored/sent verbatim
     */
    void enqueue(String tenantId, String eventType, String payloadJson);
}
