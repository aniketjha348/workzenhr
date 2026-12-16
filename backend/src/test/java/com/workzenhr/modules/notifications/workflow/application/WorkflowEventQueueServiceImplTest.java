package com.workzenhr.modules.notifications.workflow.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.notifications.workflow.domain.WorkflowEventQueue;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowEventQueueStatus;
import com.workzenhr.modules.notifications.workflow.infrastructure.WorkflowEventQueueRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Drain tests run against a fake repository implementing the production
 * claim semantics over a shared in-memory store: {@code claimPendingBatch}
 * flips the oldest PENDING rows of the tenant to PROCESSING (uniformly
 * counting the attempt, like the native UPDATE) and leaves them PROCESSING
 * until the terminal save — the in-memory analogue of the
 * {@code FOR UPDATE SKIP LOCKED} row locks a real drain holds to its
 * transaction end. The read-back finder returns only the rows claimed by
 * the most recent claim call, modelling READ COMMITTED visibility (a real
 * concurrent drain cannot see another drain's uncommitted PROCESSING
 * rows). That is what makes the sequential race simulations below
 * meaningful: a second drain starting while the first is mid-batch sees
 * the claimed rows as locked and must not take them.
 */
class WorkflowEventQueueServiceImplTest {

    private static final String TENANT = "tenant-1";

    private final List<WorkflowEventQueue> store = new ArrayList<>();
    private WorkflowEventQueueRepository queueRepository;
    private WorkflowRuleEngine engine;
    private WorkflowEventQueueServiceImpl service;

    @BeforeEach
    void setUp() {
        queueRepository = fakeQueueRepository(store);
        engine = mock(WorkflowRuleEngine.class);
        service = new WorkflowEventQueueServiceImpl(queueRepository, engine);
    }

    /**
     * Mockito-backed fake implementing claim + read-back semantics on the
     * shared store (one store can back two service instances to simulate
     * concurrent drains / two replicas sequentially).
     */
    private static WorkflowEventQueueRepository fakeQueueRepository(List<WorkflowEventQueue> store) {
        WorkflowEventQueueRepository repo = mock(WorkflowEventQueueRepository.class);
        // Rows claimed by the most recent claimPendingBatch call: the
        // sequential stand-in for "rows this transaction can see as
        // PROCESSING" (READ COMMITTED hides other drains' uncommitted
        // claims, so a read-back only ever returns its own claim's rows).
        AtomicReference<List<WorkflowEventQueue>> lastClaimed = new AtomicReference<>(List.of());
        when(repo.save(any(WorkflowEventQueue.class))).thenAnswer(inv -> {
            WorkflowEventQueue row = inv.getArgument(0);
            if (!store.contains(row)) {
                store.add(row);
            }
            return row;
        });
        when(repo.claimPendingBatch(anyString(), anyInt())).thenAnswer(inv -> {
            String tenant = inv.getArgument(0);
            int limit = inv.getArgument(1);
            List<WorkflowEventQueue> claimed = store.stream()
                    .filter(r -> tenant.equals(r.getTenantId())
                            && r.getStatus() == WorkflowEventQueueStatus.PENDING)
                    .sorted(Comparator.comparing(WorkflowEventQueue::getCreatedAt,
                            Comparator.nullsFirst(Comparator.naturalOrder())))
                    .limit(limit)
                    .toList();
            for (WorkflowEventQueue row : claimed) {
                row.setStatus(WorkflowEventQueueStatus.PROCESSING);
                row.setAttempts(row.getAttempts() + 1);
            }
            lastClaimed.set(claimed);
            return claimed.size();
        });
        when(repo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            return store.stream().filter(r -> id.equals(r.getId())).findFirst();
        });
        when(repo.findByTenantIdAndStatusOrderByCreatedAtAsc(anyString(), any(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    String tenant = inv.getArgument(0);
                    WorkflowEventQueueStatus status = inv.getArgument(1);
                    Pageable pageable = inv.getArgument(2);
                    return lastClaimed.get().stream()
                            .filter(r -> tenant.equals(r.getTenantId()) && r.getStatus() == status)
                            .sorted(Comparator.comparing(WorkflowEventQueue::getCreatedAt,
                                    Comparator.nullsFirst(Comparator.naturalOrder())))
                            .limit(pageable.getPageSize())
                            .toList();
                });
        return repo;
    }

    private static WorkflowEventQueue row(String id, String tenantId, String eventType, String payload) {
        WorkflowEventQueue row = new WorkflowEventQueue(tenantId, eventType, payload);
        row.setId(id);
        return row;
    }

    private WorkflowEventQueue seed(WorkflowEventQueue row) {
        store.add(row);
        return row;
    }

    // ---------------------------------------------------------------- enqueue

    @Test
    void enqueueSavesOnePendingRowWithAttemptsZero() {
        service.enqueue(TENANT, "leave.decided", "{\"status\":\"APPROVED\"}");

        ArgumentCaptor<WorkflowEventQueue> captor = ArgumentCaptor.forClass(WorkflowEventQueue.class);
        verify(queueRepository).save(captor.capture());
        WorkflowEventQueue saved = captor.getValue();
        assertEquals(TENANT, saved.getTenantId());
        assertEquals("leave.decided", saved.getEventType());
        assertEquals("{\"status\":\"APPROVED\"}", saved.getPayloadJson());
        assertEquals(WorkflowEventQueueStatus.PENDING, saved.getStatus());
        assertEquals(0, saved.getAttempts());
        assertNull(saved.getProcessedAt());
        verify(engine, never()).evaluate(any(), any(), any());
    }

    @Test
    void enqueueBlankArgumentsAreNoOps() {
        service.enqueue(" ", "leave.decided", "{}");
        service.enqueue(TENANT, " ", "{}");
        service.enqueue(TENANT, "leave.decided", " ");
        service.enqueue(null, null, null);

        verify(queueRepository, never()).save(any());
    }

    // ------------------------------------------------------------------- drain

    @Test
    void drainMarksPendingRowProcessingThenDoneWithAttemptCounted() {
        WorkflowEventQueue pending = seed(row("q1", TENANT, "leave.decided", "{\"status\":\"APPROVED\"}"));

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 10);

        assertEquals(1, result.attempted());
        assertEquals(1, result.done());
        assertEquals(0, result.retried());
        assertEquals(0, result.failed());
        verify(engine).evaluate(TENANT, "leave.decided", "{\"status\":\"APPROVED\"}");
        assertEquals(WorkflowEventQueueStatus.DONE, pending.getStatus());
        assertEquals(1, pending.getAttempts());
        assertNull(pending.getLastError());
        assertNotNull(pending.getProcessedAt());
        // The claim is the atomic batch UPDATE (no per-row claim save); the
        // only save is the terminal mark.
        verify(queueRepository).claimPendingBatch(TENANT, 10);
        verify(queueRepository, times(1)).save(pending);
    }

    @Test
    void drainEvaluatesRowsInTheOrderReturnedOldestFirst() {
        WorkflowEventQueue first = row("q1", TENANT, "leave.decided", "{\"n\":1}");
        first.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        WorkflowEventQueue second = row("q2", TENANT, "leave.decided", "{\"n\":2}");
        second.setCreatedAt(Instant.parse("2026-01-01T00:01:00Z"));
        // Seeded newest-first: ordering must come from created_at, not insertion.
        seed(second);
        seed(first);

        service.drainTenant(TENANT, 10);

        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(engine);
        inOrder.verify(engine).evaluate(TENANT, "leave.decided", "{\"n\":1}");
        inOrder.verify(engine).evaluate(TENANT, "leave.decided", "{\"n\":2}");
        // The ordering contract lives in the claim query (created_at ASC)
        // and the claimed-batch read-back (same ordering).
        verify(queueRepository).claimPendingBatch(eq(TENANT), eq(10));
        verify(queueRepository).findByTenantIdAndStatusOrderByCreatedAtAsc(
                eq(TENANT), eq(WorkflowEventQueueStatus.PROCESSING), any(Pageable.class));
    }

    @Test
    void drainFailureBelowCapReturnsRowToPendingWithErrorRecorded() {
        WorkflowEventQueue pending = seed(row("q1", TENANT, "leave.decided", "{}"));
        when(engine.evaluate(any(), any(), any()))
                .thenThrow(new IllegalStateException("rules repository exploded"));

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 10);

        assertEquals(1, result.attempted());
        assertEquals(0, result.done());
        assertEquals(1, result.retried());
        assertEquals(0, result.failed());
        assertEquals(WorkflowEventQueueStatus.PENDING, pending.getStatus());
        assertEquals(1, pending.getAttempts());
        assertTrue(pending.getLastError().contains("IllegalStateException"), pending.getLastError());
        assertNotNull(pending.getProcessedAt());
    }

    @Test
    void drainFailureOnLastAllowedAttemptIsTerminalFailed() {
        WorkflowEventQueue pending = row("q1", TENANT, "leave.decided", "{}");
        pending.setAttempts(4);
        seed(pending);
        when(engine.evaluate(any(), any(), any()))
                .thenThrow(new IllegalStateException("still broken"));

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 10);

        assertEquals(1, result.failed());
        assertEquals(0, result.retried());
        assertEquals(WorkflowEventQueueStatus.FAILED, pending.getStatus());
        assertEquals(5, pending.getAttempts(), "claim spent the 5th (last) attempt, then failure is terminal");
        assertTrue(pending.getLastError().contains("still broken"), pending.getLastError());
    }

    @Test
    void drainRowWithBudgetAlreadySpentFailsWithoutEvaluatingOrSpendingAnAttempt() {
        WorkflowEventQueue pending = row("q1", TENANT, "leave.decided", "{}");
        pending.setAttempts(5);
        seed(pending);

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 10);

        assertEquals(1, result.attempted());
        assertEquals(1, result.failed());
        assertEquals(WorkflowEventQueueStatus.FAILED, pending.getStatus());
        assertEquals(5, pending.getAttempts(), "an already-spent budget spends no further attempt");
        assertEquals("attempt budget exhausted", pending.getLastError());
        assertNotNull(pending.getProcessedAt());
        verify(engine, never()).evaluate(any(), any(), any());
    }

    @Test
    void drainOneRowFailureDoesNotStopSiblingRows() {
        WorkflowEventQueue bad = seed(row("q1", TENANT, "leave.decided", "{\"bad\":true}"));
        WorkflowEventQueue good = seed(row("q2", TENANT, "leave.decided", "{\"status\":\"APPROVED\"}"));
        when(engine.evaluate(eq(TENANT), eq("leave.decided"), eq("{\"bad\":true}")))
                .thenThrow(new IllegalStateException("poison event"));

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 10);

        assertEquals(2, result.attempted());
        assertEquals(1, result.done());
        assertEquals(1, result.retried());
        assertEquals(WorkflowEventQueueStatus.PENDING, bad.getStatus());
        assertEquals(WorkflowEventQueueStatus.DONE, good.getStatus());
    }

    @Test
    void drainNeverTouchesForeignTenantRows() {
        WorkflowEventQueue foreign = seed(row("q-foreign", "tenant-2", "leave.decided", "{}"));
        WorkflowEventQueue own = seed(row("q1", TENANT, "leave.decided", "{}"));

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 10);

        assertEquals(1, result.attempted());
        assertEquals(1, result.done());
        verify(engine, times(1)).evaluate(any(), any(), any());
        assertEquals(WorkflowEventQueueStatus.PENDING, foreign.getStatus());
        assertEquals(0, foreign.getAttempts());
        assertEquals(WorkflowEventQueueStatus.DONE, own.getStatus());
    }

    @Test
    void drainSkipsForeignTenantRowsLeakedIntoTheClaimedReadBack() {
        // Defence in depth: even if a read-back somehow returned another
        // tenant's PROCESSING row, the service must skip it untouched.
        WorkflowEventQueueRepository leakyRepo = mock(WorkflowEventQueueRepository.class);
        WorkflowEventQueue foreign = row("q-foreign", "tenant-2", "leave.decided", "{}");
        foreign.setStatus(WorkflowEventQueueStatus.PROCESSING);
        foreign.setAttempts(1);
        WorkflowEventQueue own = row("q1", TENANT, "leave.decided", "{}");
        own.setStatus(WorkflowEventQueueStatus.PROCESSING);
        own.setAttempts(1);
        when(leakyRepo.claimPendingBatch(eq(TENANT), anyInt())).thenReturn(2);
        when(leakyRepo.findByTenantIdAndStatusOrderByCreatedAtAsc(
                eq(TENANT), eq(WorkflowEventQueueStatus.PROCESSING), any(Pageable.class)))
                .thenReturn(List.of(foreign, own));
        when(leakyRepo.save(any(WorkflowEventQueue.class))).thenAnswer(inv -> inv.getArgument(0));
        when(leakyRepo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            return java.util.stream.Stream.of(foreign, own)
                    .filter(r -> id.equals(r.getId())).findFirst();
        });
        WorkflowEventQueueServiceImpl leakyService = new WorkflowEventQueueServiceImpl(leakyRepo, engine);

        WorkflowEventDrainResult result = leakyService.drainTenant(TENANT, 10);

        assertEquals(1, result.attempted());
        assertEquals(1, result.done());
        verify(engine).evaluate(TENANT, "leave.decided", "{}");
        assertEquals(WorkflowEventQueueStatus.PROCESSING, foreign.getStatus(), "foreign row untouched");
        assertEquals(1, foreign.getAttempts());
        assertEquals(WorkflowEventQueueStatus.DONE, own.getStatus());
    }

    @Test
    void drainSkipsStaleNonProcessingSnapshotsInTheReadBack() {
        WorkflowEventQueueRepository staleRepo = mock(WorkflowEventQueueRepository.class);
        WorkflowEventQueue stale = row("q1", TENANT, "leave.decided", "{}");
        stale.setAttempts(1); // still PENDING in this stale snapshot
        when(staleRepo.claimPendingBatch(eq(TENANT), anyInt())).thenReturn(1);
        when(staleRepo.findByTenantIdAndStatusOrderByCreatedAtAsc(
                eq(TENANT), eq(WorkflowEventQueueStatus.PROCESSING), any(Pageable.class)))
                .thenReturn(List.of(stale));
        when(staleRepo.findById("q1")).thenReturn(java.util.Optional.of(stale));
        WorkflowEventQueueServiceImpl staleService = new WorkflowEventQueueServiceImpl(staleRepo, engine);

        WorkflowEventDrainResult result = staleService.drainTenant(TENANT, 10);

        assertEquals(0, result.attempted());
        verify(engine, never()).evaluate(any(), any(), any());
        verify(staleRepo, never()).save(any());
    }

    @Test
    void drainBoundsTheClaimBatchAndIgnoresStrandedProcessingRows() {
        WorkflowEventQueue stranded = row("q-stranded", TENANT, "leave.decided", "{}");
        stranded.setStatus(WorkflowEventQueueStatus.PROCESSING);
        seed(stranded);

        WorkflowEventDrainResult result = service.drainTenant(TENANT, 0);

        assertEquals(0, result.attempted());
        verify(engine, never()).evaluate(any(), any(), any());
        ArgumentCaptor<Integer> limitCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(queueRepository).claimPendingBatch(eq(TENANT), limitCaptor.capture());
        assertEquals(50, limitCaptor.getValue(), "limit 0 falls back to the default batch");
        assertEquals(WorkflowEventQueueStatus.PROCESSING, stranded.getStatus());
        assertEquals(0, stranded.getAttempts(), "the claim only ever takes PENDING rows");

        // And the ceiling: an over-large limit is capped at MAX_BATCH.
        service.drainTenant(TENANT, 999);
        verify(queueRepository).claimPendingBatch(eq(TENANT), eq(200));
    }

    @Test
    void drainBlankTenantAndEmptyQueueAreEmptyResults() {
        assertEquals(WorkflowEventDrainResult.empty(), service.drainTenant(" ", 10));
        verify(queueRepository, never()).claimPendingBatch(anyString(), anyInt());
        assertEquals(WorkflowEventDrainResult.empty(), service.drainTenant(TENANT, 10));
        verify(engine, never()).evaluate(any(), any(), any());
    }

    // ------------------------------------------------------------ claim races

    /**
     * Sequential simulation of two concurrent drains (prompt job vs daily
     * ops / another replica): drain A claims the only due row and is
     * mid-evaluation (row PROCESSING = locked in the fake, exactly the
     * state {@code FOR UPDATE SKIP LOCKED} row locks produce) when drain B
     * starts on the SAME store. B's claim must come back empty and B must
     * evaluate nothing; A then completes the row exactly once. Before the
     * atomic claim, B would have read the same PENDING snapshot and
     * double-evaluated it.
     */
    @Test
    void concurrentDrainGetsNothingWhileAnotherDrainHoldsTheClaim() {
        WorkflowEventQueue only = seed(row("q1", TENANT, "leave.decided", "{\"n\":1}"));
        WorkflowRuleEngine engineB = mock(WorkflowRuleEngine.class);
        WorkflowEventQueueServiceImpl serviceB = new WorkflowEventQueueServiceImpl(queueRepository, engineB);
        AtomicReference<WorkflowEventDrainResult> resultB = new AtomicReference<>();
        when(engine.evaluate(any(), any(), any())).thenAnswer(inv -> {
            // Drain B starts while drain A is evaluating (A holds the claim).
            resultB.set(serviceB.drainTenant(TENANT, 10));
            return null;
        });

        WorkflowEventDrainResult resultA = service.drainTenant(TENANT, 10);

        assertEquals(1, resultA.done());
        assertEquals(WorkflowEventDrainResult.empty(), resultB.get(),
                "second concurrent claim must be empty (SKIP LOCKED on A's rows)");
        verify(engineB, never()).evaluate(any(), any(), any());
        assertEquals(WorkflowEventQueueStatus.DONE, only.getStatus());
        assertEquals(1, only.getAttempts(), "evaluated exactly once, by A only");
        verify(queueRepository, times(2)).claimPendingBatch(eq(TENANT), anyInt());
    }

    /**
     * Disjoint-claim simulation: with two due rows and a batch limit of 1,
     * drain A claims the oldest; drain B (starting during A's evaluation)
     * must skip A's locked row and claim the NEXT one — each row evaluated
     * exactly once, by exactly one drain, oldest-first per claim.
     */
    @Test
    void concurrentDrainsClaimDisjointRowsOldestFirst() {
        WorkflowEventQueue first = row("q1", TENANT, "leave.decided", "{\"n\":1}");
        first.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        WorkflowEventQueue second = row("q2", TENANT, "leave.decided", "{\"n\":2}");
        second.setCreatedAt(Instant.parse("2026-01-01T00:01:00Z"));
        seed(first);
        seed(second);
        WorkflowRuleEngine engineB = mock(WorkflowRuleEngine.class);
        WorkflowEventQueueServiceImpl serviceB = new WorkflowEventQueueServiceImpl(queueRepository, engineB);
        AtomicReference<WorkflowEventDrainResult> resultB = new AtomicReference<>();
        when(engine.evaluate(any(), any(), any())).thenAnswer(inv -> {
            resultB.set(serviceB.drainTenant(TENANT, 1));
            return null;
        });

        WorkflowEventDrainResult resultA = service.drainTenant(TENANT, 1);

        assertEquals(1, resultA.done());
        assertEquals(1, resultB.get().attempted());
        assertEquals(1, resultB.get().done());
        verify(engine).evaluate(TENANT, "leave.decided", "{\"n\":1}");
        verify(engineB).evaluate(TENANT, "leave.decided", "{\"n\":2}");
        verify(engine, times(1)).evaluate(any(), any(), any());
        verify(engineB, times(1)).evaluate(any(), any(), any());
        assertEquals(WorkflowEventQueueStatus.DONE, first.getStatus());
        assertEquals(WorkflowEventQueueStatus.DONE, second.getStatus());
        assertEquals(1, first.getAttempts());
        assertEquals(1, second.getAttempts());
    }

    /**
     * Code-inspection proof for the production claim SQL (no DB in this
     * suite): the repository's claim must be a @Modifying native UPDATE
     * that selects PENDING rows oldest-first under FOR UPDATE SKIP LOCKED
     * and flips them to PROCESSING with the attempt counted.
     */
    @Test
    void claimQueryIsAtomicSkipLockedUpdateOldestFirst() throws Exception {
        var method = WorkflowEventQueueRepository.class.getMethod(
                "claimPendingBatch", String.class, int.class);
        assertNotNull(method.getAnnotation(Modifying.class), "claim must be a @Modifying update");
        Query query = method.getAnnotation(Query.class);
        assertNotNull(query);
        assertTrue(query.nativeQuery(), "claim must be native SQL (no JPQL SKIP LOCKED)");
        String sql = query.value();
        assertTrue(sql.contains("UPDATE workflow_event_queue"), sql);
        assertTrue(sql.contains("status = 'PROCESSING'"), sql);
        assertTrue(sql.contains("attempts + 1"), sql);
        assertTrue(sql.contains("status = 'PENDING'"), sql);
        assertTrue(sql.contains("ORDER BY created_at ASC"), sql);
        assertTrue(sql.contains("LIMIT :limit"), sql);
        assertTrue(sql.contains("FOR UPDATE SKIP LOCKED"), sql);
        String tenantFilter = sql.substring(0, sql.indexOf("FOR UPDATE SKIP LOCKED"));
        assertTrue(tenantFilter.contains("tenant_id = :tenantId"),
                "claim stays per-tenant: " + sql);
    }
}
