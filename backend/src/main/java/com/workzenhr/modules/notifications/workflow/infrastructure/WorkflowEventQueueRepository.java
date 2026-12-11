package com.workzenhr.modules.notifications.workflow.infrastructure;

import com.workzenhr.modules.notifications.workflow.domain.WorkflowEventQueue;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowEventQueueStatus;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkflowEventQueueRepository extends JpaRepository<WorkflowEventQueue, String> {

    /**
     * Drain source: rows of one tenant in one status, oldest first (FIFO —
     * events for a tenant evaluate in the order producers fired them). The
     * drain reads through this finder with status PROCESSING immediately
     * after {@link #claimPendingBatch} in the same transaction, so it sees
     * exactly the rows its own claim flipped (committed PROCESSING rows do
     * not exist in normal operation: the terminal mark is written in the
     * same batch transaction that claimed the row, and a crashed batch
     * rolls its claim back to PENDING).
     */
    List<WorkflowEventQueue> findByTenantIdAndStatusOrderByCreatedAtAsc(
            String tenantId, WorkflowEventQueueStatus status, Pageable pageable);

    /**
     * Atomic batch claim (claim-per-row hardening, PostgreSQL): flips up to
     * {@code limit} oldest PENDING rows of one tenant to PROCESSING and
     * counts the attempt in one UPDATE, locking the selected rows
     * {@code FOR UPDATE SKIP LOCKED} until the caller's transaction ends.
     *
     * <p>This replaces the old read-PENDING-then-set-in-Java claim, under
     * which two concurrent drains (prompt {@code workflow-evaluate} job vs
     * daily ops, or two replicas) could read the same PENDING snapshot and
     * both evaluate the same row. Now the row lock is taken by the claim
     * statement itself: a concurrent claim's sub-select skips rows locked
     * by an in-flight drain and claims a disjoint (possibly empty) set, so
     * one row is evaluated by at most one drain. After the claiming
     * transaction commits, the row's terminal/retry status is what the
     * next claim sees; if the transaction rolls back, the claim rolls back
     * with it and the row is redelivered by a later drain (at-least-once
     * is preserved, see the queue service javadoc).
     *
     * <p>Attempt counting: the claim increments {@code attempts} by one
     * for every swept row, uniformly. Rows already at/over the cap are
     * still claimed into the batch (so they keep their oldest-first slot);
     * post-claim they read {@code attempts > cap}, which is how the
     * service tells them apart from a row whose last allowed attempt this
     * claim just spent ({@code attempts == cap} after the claim). The
     * service fails the already-spent rows terminally on sight without
     * evaluating and restores their pre-claim count (a row that is never
     * evaluated spends no attempt — the exact pre-claim semantics).
     *
     * <p>Native SQL because {@code FOR UPDATE SKIP LOCKED} has no JPQL
     * equivalent. {@code clearAutomatically}/{@code flushAutomatically}
     * keep the persistence context consistent with the bulk update (the
     * service fetches the claimed PROCESSING rows right after).
     *
     * @return number of rows claimed by this call (0 when nothing was due
     *         or every due row was locked by a concurrent drain)
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE workflow_event_queue "
            + "SET status = 'PROCESSING', "
            + "attempts = attempts + 1 "
            + "WHERE id IN ("
            + "SELECT id FROM workflow_event_queue "
            + "WHERE tenant_id = :tenantId AND status = 'PENDING' "
            + "ORDER BY created_at ASC "
            + "LIMIT :limit "
            + "FOR UPDATE SKIP LOCKED"
            + ")", nativeQuery = true)
    int claimPendingBatch(@Param("tenantId") String tenantId,
                          @Param("limit") int limit);
}
