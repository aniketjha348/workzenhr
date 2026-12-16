package com.workzenhr.modules.notifications.workflow.infrastructure;

import com.workzenhr.modules.notifications.workflow.application.WorkflowEventQueueService;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import com.workzenhr.platform.worker.application.JobQueuePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Notifications-owned adapter for {@link WorkflowTriggerPort} (async since
 * V26): {@code fire()} only enqueues one durable
 * {@code workflow_event_queue} row via {@link WorkflowEventQueueService}
 * (joining the producer transaction, outbox-style — commit/rollback of the
 * business write applies to the row atomically) and returns immediately. No
 * rule evaluation happens on the producer thread any more; the
 * {@code workflow-evaluate} worker drains the row later. See the port
 * javadoc for the full semantics change from the V23 synchronous model.
 *
 * <p><b>Prompt drain (Wave T4):</b> after the durable row is inserted,
 * {@code fire()} also enqueues a payload-free {@code workflow-evaluate} job
 * ({@link JobQueuePort#enqueue(String, String, String)} — job name + trigger
 * + tenant only) so the queue consumer ({@code JobQueueExecution}, which
 * routes by {@link com.workzenhr.platform.worker.application.WorkerJobPort#jobName()}
 * to {@link WorkflowEvaluateWorkerJob}) drains promptly instead of waiting
 * for the daily-ops run. The job carries no event payload — the handler
 * re-scans every live tenant and drains their PENDING rows, so the DB row
 * stays the single source of truth. The prompt enqueue is a Redis/infra
 * side effect outside the producer transaction: it may run before the
 * producer commits (the drain then finds no visible row and the event is
 * picked up by the next pass) or survive a rollback (a harmless empty
 * drain). Its failure is therefore swallowed and logged as a warning —
 * the queue row still remains for the daily drain, so a broken Redis can
 * never fail or delay the producer.
 *
 * <p>Exactly-once is NOT claimed for the prompt path: duplicate prompt
 * jobs (one per fired event), the daily run, and multi-instance drains
 * all trigger the same drain. What IS guaranteed is that concurrent
 * drains never evaluate the same row twice: the drain's atomic
 * {@code FOR UPDATE SKIP LOCKED} claim (see
 * {@link WorkflowEventQueueRepository#claimPendingBatch}) hands disjoint
 * row sets to overlapping drains, across replicas too. At-least-once
 * still holds the other way — a drain that crashes after an action's
 * external effect but before commit rolls its claim back and the row is
 * redelivered by a later drain (attempts cap 5, see
 * {@link WorkflowEventQueueService}); the DB row, not the Redis job,
 * remains the durability mechanism.
 *
 * <p>Deliberately unlike the webhook adapter, this port NEVER propagates
 * enqueue failures to the producer: blank tenant/event/payload is a no-op,
 * and any {@link RuntimeException} from the enqueue is swallowed (and logged
 * without the payload) because a broken workflow queue must not roll back
 * the business write that fired it — the one documented caveat is a JPA
 * flush failure inside the shared transaction marking it rollback-only,
 * now scoped to the single-row insert (see the port javadoc).
 */
@Component
public class WorkflowTriggerPortAdapter implements WorkflowTriggerPort {

    private static final Logger log = LoggerFactory.getLogger(WorkflowTriggerPortAdapter.class);

    private final WorkflowEventQueueService workflowEventQueueService;
    /** Prompt-drain job queue; null provider (legacy 1-arg ctor) = daily drain only. */
    private final ObjectProvider<JobQueuePort> jobQueueProvider;

    @Autowired
    public WorkflowTriggerPortAdapter(WorkflowEventQueueService workflowEventQueueService,
                                      ObjectProvider<JobQueuePort> jobQueueProvider) {
        this.workflowEventQueueService = workflowEventQueueService;
        this.jobQueueProvider = jobQueueProvider;
    }

    /** Legacy construction (existing tests): durable enqueue only, no prompt drain. */
    public WorkflowTriggerPortAdapter(WorkflowEventQueueService workflowEventQueueService) {
        this(workflowEventQueueService, null);
    }

    @Override
    public void fire(String tenantId, String eventType, String payloadJson) {
        if (isBlank(tenantId) || isBlank(eventType) || isBlank(payloadJson)) {
            return;
        }
        try {
            workflowEventQueueService.enqueue(tenantId, eventType, payloadJson);
        } catch (RuntimeException e) {
            log.warn("workflow enqueue failed for tenant {} event {}: {}",
                    tenantId, eventType, e.getClass().getSimpleName());
            return;
        }
        promptDrain(tenantId, eventType);
    }

    /**
     * Best-effort prompt: enqueue one payload-free {@code workflow-evaluate}
     * job for this tenant so the consumer drains the just-written row now
     * instead of on the daily run. Any failure (no queue bean, Redis down)
     * is logged and swallowed — the durable row remains for the daily
     * drain, so the producer is never failed by the job queue.
     */
    private void promptDrain(String tenantId, String eventType) {
        if (jobQueueProvider == null) {
            return;
        }
        try {
            JobQueuePort queue = jobQueueProvider.getIfAvailable();
            if (queue != null) {
                queue.enqueue(WorkflowEvaluateWorkerJob.JOB_NAME, eventType, tenantId);
            }
        } catch (RuntimeException e) {
            log.warn("workflow prompt-drain enqueue failed for tenant {} event {} job {}: {}"
                    + " — queue row remains for the daily drain",
                    tenantId, eventType, WorkflowEvaluateWorkerJob.JOB_NAME,
                    e.getClass().getSimpleName());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
