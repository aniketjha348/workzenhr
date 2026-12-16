package com.workzenhr.modules.notifications.workflow.application;

import com.workzenhr.modules.notifications.workflow.domain.WorkflowEventQueue;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowEventQueueStatus;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowEventQueueRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Async queue drain (V26) around the unchanged synchronous engine.
 *
 * <p><b>Claim (atomic, multi-replica safe):</b> a drain no longer reads
 * PENDING rows and flips them in Java — that read-then-set claim raced:
 * two concurrent drains (prompt {@code workflow-evaluate} job vs daily
 * ops, a retry overlapping a manual drain, or simply two replicas running
 * the worker) could read the same PENDING snapshot and both evaluate the
 * same row. Instead {@link WorkflowEventQueueRepository#claimPendingBatch}
 * flips the oldest {@code limit} PENDING rows of the tenant to PROCESSING
 * (and counts the attempt) in ONE native UPDATE whose sub-select takes
 * those rows {@code FOR UPDATE SKIP LOCKED}. Row locks are
 * database-global, not JVM-local, so this holds across replicas sharing
 * the database with no extra coordination.
 *
 * <p><b>Transaction shape (per-row drain, W4):</b> one {@code drainTenant}
 * call is an orchestrator, not one long batch transaction. Three short
 * {@code REQUIRES_NEW} boundaries (via a {@link TransactionTemplate} over
 * the application {@link PlatformTransactionManager} — the
 * {@code TenantScopedTransactionManager}) run in strict order:
 * <ol>
 *   <li><b>Claim tx</b> — the atomic SKIP LOCKED claim UPDATE plus the
 *       read-back of exactly the rows this claim flipped (same tx, so the
 *       read-back can only see this drain's own claim), returning only
 *       their ids (+ post-claim attempt counts). The tx <b>commits
 *       before any evaluation starts</b>: the row locks are released and
 *       the claimed rows are visible to other drains as committed
 *       PROCESSING, so a concurrent claim skips them (it only ever takes
 *       PENDING rows) and takes a disjoint set — possibly empty — never
 *       blocking on them, never double-evaluating. Lock/connection hold
 *       time drops from "the whole batch" (bounded 50/200 rows, engine
 *       included) to one UPDATE + one read.</li>
 *   <li><b>Row tx (one per claimed row)</b> — reloads the row by id,
 *       re-checks tenant + PROCESSING, evaluates through the engine (its
 *       execution rows join this tx) and writes the terminal DONE mark.
 *       Commit makes engine writes and the queue mark atomic <i>per
 *       row</i>: a sibling's failure can no longer roll back rows already
 *       evaluated, and a JPA failure that marks this tx rollback-only
 *       (e.g. the execution insert itself) rolls back only this row's tx
 *       instead of the whole batch (the documented limit of the U4
 *       single-batch shape and of the webhook {@code deliverPending}
 *       batch). External side effects already performed inside the tx
 *       (e.g. an SMTP send) are not undone by a rollback — delivery stays
 *       at-least-once exactly as before: a rollback after an external
 *       effect replays the row on a later drain.</li>
 *   <li><b>Failure-mark tx</b> — only when the row tx rolled back. Runs
 *       in a NEW transaction (the rolled-back tx is unusable): reloads
 *       the row, records {@code last_error} + {@code processed_at} and
 *       puts it back to PENDING for retry, or terminal FAILED when the
 *       attempt cap is spent. The claim tx already committed, so the
 *       attempt increment survives the row rollback and the next drain
 *       reclaims the row — it is never lost.</li>
 * </ol>
 * {@code drainTenant} itself carries no {@code @Transactional}: when a
 * caller tx is active, each boundary above suspends it
 * ({@code REQUIRES_NEW}) so the claim-commit-before-evaluate ordering
 * holds regardless of the caller. The transaction-template fields are
 * built from the injected transaction manager; without one (unit tests,
 * no-DB slices) the {@code in*Transaction} methods execute the work
 * directly — the same code path, just no physical tx boundary — which is
 * also the override point tests use to fake commit/rollback semantics.
 *
 * <p><b>Crash window, honestly:</b> because the claim commits before
 * evaluation, a process crash between claim commit and a row's terminal
 * mark leaves that row committed-PROCESSING (the U4 single-batch shape
 * could not strand rows: its claim rolled back with the batch). The
 * claim only takes PENDING rows, so a stranded PROCESSING row is ignored
 * by later drains until ops requeues it; there is no claimed-at column
 * in V26 to age this by (a follow-up reaper would need one). This is the
 * accepted trade for per-row commit isolation and short lock holds.
 *
 * <p><b>Attempt accounting (unchanged from U4):</b> {@code attempts}
 * increments for every swept row in the claim UPDATE, before evaluation
 * (webhook-delivery precedent), and that increment is committed by the
 * claim tx, so it survives any later row rollback. Success on any
 * attempt is DONE. {@link #MAX_ATTEMPTS} failures is terminal FAILED. A
 * PENDING row already at the cap (cap lowered after enqueue, out-of-band
 * edit) reads {@code attempts > cap} after the uniform claim increment —
 * distinct from a row whose last allowed attempt this claim just spent
 * ({@code attempts == cap}) — and fails terminally on sight without
 * evaluating; because it never evaluates, it spends no attempt, so the
 * service restores its pre-claim count (the value the pre-claim drain
 * kept). The same restore applies on the failure-mark path, where
 * {@code attempts > cap} can only mean the row never evaluated.
 *
 * <p><b>Tenant isolation &amp; RLS binding:</b> every boundary is a real
 * transaction begin, so {@code TenantScopedTransactionManager} re-resolves
 * and re-applies the tenant RLS binding at each row tx, exactly as it did
 * per batch before. Worker threads carry no session/host/machine tenant
 * context, so — as with every existing worker (webhook, leave accrual) —
 * they bind at platform scope and tenant isolation rests on the
 * tenant-scoped claim/read-back queries plus the per-row reload
 * re-checks below (a leaked foreign-tenant or non-PROCESSING row is
 * skipped untouched, never evaluated against the wrong tenant's rules).
 * A direct {@code drainTenant} call on a tenant-request thread re-binds
 * that same tenant at every row tx (the thread-local context is constant
 * across the loop). No ThreadLocal is fabricated per row: a
 * {@code TenantContext} needs host-resolved slug/host/timezone fields a
 * tenant id alone cannot supply, and the machine holder is
 * connector-auth-only by contract.
 */
@Service
public class WorkflowEventQueueServiceImpl implements WorkflowEventQueueService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEventQueueServiceImpl.class);

    /** Hard cap on drain attempts per row, then terminal FAILED. */
    static final int MAX_ATTEMPTS = 5;

    /** Default/ceiling batch size for one {@code drainTenant} pass. */
    static final int DEFAULT_BATCH = 50;
    static final int MAX_BATCH = 200;

    /** Bound on a recorded {@code last_error} (payload-free engine failure text). */
    private static final int MAX_LAST_ERROR_LENGTH = 1000;

    private final WorkflowEventQueueRepository queueRepository;
    private final WorkflowRuleEngine workflowRuleEngine;

    /**
     * REQUIRES_NEW template over the application transaction manager;
     * {@code null} when no manager is available (unit tests / no-DB
     * slices), in which case the {@code in*Transaction} methods run the
     * work directly.
     */
    private final TransactionTemplate requiresNewTemplate;

    @Autowired
    public WorkflowEventQueueServiceImpl(WorkflowEventQueueRepository queueRepository,
                                         WorkflowRuleEngine workflowRuleEngine,
                                         ObjectProvider<PlatformTransactionManager> transactionManagerProvider) {
        this(queueRepository, workflowRuleEngine,
                transactionManagerProvider == null ? null : transactionManagerProvider.getIfAvailable());
    }

    /** Legacy/test construction without a transaction manager (direct execution). */
    public WorkflowEventQueueServiceImpl(WorkflowEventQueueRepository queueRepository,
                                         WorkflowRuleEngine workflowRuleEngine) {
        this(queueRepository, workflowRuleEngine, (PlatformTransactionManager) null);
    }

    /** Test construction with an explicit (possibly fake) transaction manager. */
    WorkflowEventQueueServiceImpl(WorkflowEventQueueRepository queueRepository,
                                  WorkflowRuleEngine workflowRuleEngine,
                                  PlatformTransactionManager transactionManager) {
        this.queueRepository = queueRepository;
        this.workflowRuleEngine = workflowRuleEngine;
        if (transactionManager == null) {
            this.requiresNewTemplate = null;
        } else {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            template.setName("workflow-event-queue");
            this.requiresNewTemplate = template;
        }
    }

    @Override
    @Transactional
    public void enqueue(String tenantId, String eventType, String payloadJson) {
        if (WorkflowJsonSupport.isBlank(tenantId) || WorkflowJsonSupport.isBlank(eventType)
                || WorkflowJsonSupport.isBlank(payloadJson)) {
            // Port contract: blank is a no-op. The adapter also guards, so
            // this is defence in depth for direct in-module callers.
            return;
        }
        queueRepository.save(new WorkflowEventQueue(
                tenantId.trim(), eventType.trim(), payloadJson));
    }

    @Override
    public WorkflowEventDrainResult drainTenant(String tenantId, int limit) {
        if (WorkflowJsonSupport.isBlank(tenantId)) {
            return WorkflowEventDrainResult.empty();
        }
        String tenant = tenantId.trim();
        int bounded = limit <= 0 ? DEFAULT_BATCH : Math.min(limit, MAX_BATCH);

        // 1) Claim tx (short, commits first): atomic UPDATE + read-back of
        //    this claim's rows inside the same tx; only ids (+ attempt
        //    snapshots) cross the boundary. PROCESSING rows become visible
        //    to other drains only at this commit — before any evaluation.
        List<ClaimedRow> claimedRows = inClaimTransaction(() -> claimBatch(tenant, bounded));
        if (claimedRows == null || claimedRows.isEmpty()) {
            return WorkflowEventDrainResult.empty();
        }

        int attempted = 0;
        int done = 0;
        int retried = 0;
        int failed = 0;
        for (ClaimedRow claimedRow : claimedRows) {
            RowOutcome outcome;
            try {
                // 2) Per-row tx: reload + recheck + evaluate + DONE mark
                //    commit (or the budget-spent FAILED mark) atomically
                //    for this row only. An exception propagates out of the
                //    callback so the template rolls this row's tx back —
                //    engine execution writes included.
                outcome = inRowTransaction(() -> evaluateClaimedRow(tenant, claimedRow));
            } catch (RuntimeException e) {
                // The row tx rolled back; the claim tx already committed,
                // so the attempt increment persists and the row is still
                // committed-PROCESSING. 3) Mark it in a NEW tx.
                outcome = inFailureMarkTransaction(
                        () -> markClaimedRowFailedAfterRollback(tenant, claimedRow, e));
                log.warn("workflow evaluation failed for tenant {} queue {} attempt {}: {}",
                        tenant, claimedRow.id(), claimedRow.attempts(),
                        e.getClass().getSimpleName());
            }
            if (outcome == null || outcome == RowOutcome.SKIPPED) {
                // Foreign-tenant leak, stale snapshot, or vanished row:
                // counted nowhere, exactly as the single-batch drain did.
                continue;
            }
            attempted++;
            switch (outcome) {
                case DONE -> done++;
                case FAILED -> failed++;
                case RETRIED -> retried++;
                case SKIPPED -> {
                    // unreachable (handled above)
                }
            }
        }
        return new WorkflowEventDrainResult(attempted, done, retried, failed);
    }

    /**
     * Claim tx body: the atomic claim UPDATE, then read back exactly the
     * rows this claim flipped (own writes are visible inside the tx;
     * other drains' claims — committed or not — are not this drain's, and
     * the read-back must therefore happen before this tx commits). Only
     * ids and post-claim attempt counts leave the tx; entities are
     * reloaded per row tx afterwards. Capped at the claimed count so a
     * misbehaving read can never widen the batch.
     */
    private List<ClaimedRow> claimBatch(String tenant, int bounded) {
        int claimed = queueRepository.claimPendingBatch(tenant, bounded);
        if (claimed <= 0) {
            return List.of();
        }
        List<WorkflowEventQueue> due = queueRepository
                .findByTenantIdAndStatusOrderByCreatedAtAsc(
                        tenant, WorkflowEventQueueStatus.PROCESSING, PageRequest.of(0, claimed));
        if (due == null || due.isEmpty()) {
            return List.of();
        }
        List<ClaimedRow> rows = new ArrayList<>();
        for (WorkflowEventQueue row : due) {
            if (rows.size() >= claimed) {
                break;
            }
            if (row == null || row.getId() == null) {
                continue;
            }
            rows.add(new ClaimedRow(row.getId(), row.getAttempts()));
        }
        return rows;
    }

    /**
     * Row tx body: reload the claimed row, re-check tenant/status, then
     * either fail it terminally on an already-spent budget (no evaluation,
     * pre-claim attempt count restored) or evaluate it and mark DONE.
     * Engine exceptions are deliberately NOT caught here: they must
     * propagate so the row tx rolls back (execution rows included) and the
     * caller marks the row in a fresh failure-mark tx.
     */
    private RowOutcome evaluateClaimedRow(String tenant, ClaimedRow claimedRow) {
        WorkflowEventQueue row = queueRepository.findById(claimedRow.id()).orElse(null);
        if (row == null) {
            return RowOutcome.SKIPPED;
        }
        // Defence in depth beyond the claim + RLS: never evaluate (or
        // mutate) another tenant's row, whatever a query returned.
        if (!tenant.equals(row.getTenantId())) {
            return RowOutcome.SKIPPED;
        }
        if (row.getStatus() != WorkflowEventQueueStatus.PROCESSING) {
            // Stale snapshot or a row finished since the claim: only rows
            // claimed by THIS drain are evaluated.
            return RowOutcome.SKIPPED;
        }
        Instant now = Instant.now();

        if (row.getAttempts() > MAX_ATTEMPTS) {
            // Budget already spent BEFORE this claim (post-claim count is
            // pre-claim + 1 for every swept row, so > cap means the
            // pre-claim count was >= cap; == cap is a live last attempt
            // evaluated below). Fail terminally on sight, without
            // evaluating, and restore the pre-claim count: a row that
            // never evaluates spends no attempt.
            row.setAttempts(row.getAttempts() - 1);
            row.setStatus(WorkflowEventQueueStatus.FAILED);
            row.setLastError(truncate("attempt budget exhausted"));
            row.setProcessedAt(now);
            queueRepository.save(row);
            return RowOutcome.FAILED;
        }

        // Attempts were already counted (and committed) by the claim tx,
        // so evaluation starts from the claimed state.
        workflowRuleEngine.evaluate(row.getTenantId(), row.getEventType(), row.getPayloadJson());
        row.setStatus(WorkflowEventQueueStatus.DONE);
        row.setLastError(null);
        row.setProcessedAt(now);
        queueRepository.save(row);
        return RowOutcome.DONE;
    }

    /**
     * Failure-mark tx body (runs after the row tx rolled back): reload the
     * row and record the failure — PENDING for a later drain while budget
     * remains, terminal FAILED at the cap. The post-claim attempt count
     * reloaded here is authoritative (the claim increment committed in the
     * claim tx and survived the row rollback).
     */
    private RowOutcome markClaimedRowFailedAfterRollback(String tenant, ClaimedRow claimedRow,
                                                         RuntimeException error) {
        WorkflowEventQueue row = queueRepository.findById(claimedRow.id()).orElse(null);
        if (row == null || !tenant.equals(row.getTenantId())
                || row.getStatus() != WorkflowEventQueueStatus.PROCESSING) {
            // Row vanished, is foreign, or was finished meanwhile: leave
            // the authoritative state untouched and count nothing.
            return RowOutcome.SKIPPED;
        }
        if (row.getAttempts() > MAX_ATTEMPTS) {
            // Only a never-evaluated (budget already spent) row can read
            // over the cap here; keep the exact U4 accounting — it spends
            // no attempt — even when its FAILED mark is what rolled the
            // row tx back in the first place.
            row.setAttempts(row.getAttempts() - 1);
        }
        row.setLastError(truncate(
                error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage())));
        row.setProcessedAt(Instant.now());
        if (row.getAttempts() >= MAX_ATTEMPTS) {
            row.setStatus(WorkflowEventQueueStatus.FAILED);
            queueRepository.save(row);
            return RowOutcome.FAILED;
        }
        row.setStatus(WorkflowEventQueueStatus.PENDING);
        queueRepository.save(row);
        return RowOutcome.RETRIED;
    }

    // ------------------------------------------------- transaction boundaries

    /**
     * Claim-tx boundary. Override point for tests without a Spring
     * transaction manager (fake commit/rollback semantics).
     */
    protected <T> T inClaimTransaction(Supplier<T> work) {
        return executeInTransaction(work);
    }

    /**
     * Per-row evaluation-tx boundary. Override point for tests without a
     * Spring transaction manager (fake commit/rollback semantics).
     */
    protected <T> T inRowTransaction(Supplier<T> work) {
        return executeInTransaction(work);
    }

    /**
     * Failure-mark-tx boundary (always a fresh tx after a row rollback).
     * Override point for tests without a Spring transaction manager.
     */
    protected <T> T inFailureMarkTransaction(Supplier<T> work) {
        return executeInTransaction(work);
    }

    private <T> T executeInTransaction(Supplier<T> work) {
        if (requiresNewTemplate == null) {
            return work.get();
        }
        return requiresNewTemplate.execute(status -> work.get());
    }

    /** What a claimed row's processing decided; SKIPPED rows count nowhere. */
    private enum RowOutcome {
        DONE,
        FAILED,
        RETRIED,
        SKIPPED
    }

    /** Id + post-claim attempts snapshot crossing the claim-tx boundary. */
    private record ClaimedRow(String id, int attempts) {
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_LAST_ERROR_LENGTH
                ? value
                : value.substring(0, MAX_LAST_ERROR_LENGTH);
    }
}
