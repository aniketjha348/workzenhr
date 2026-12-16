package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.JobQueuePort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobQueueExecutionTest {

    private static WorkerJobPort handler(String name, AtomicInteger runs, boolean fail) {
        return new WorkerJobPort() {
            @Override
            public String jobName() {
                return name;
            }

            @Override
            public WorkerJobResult run(WorkerJobContext ctx) {
                runs.incrementAndGet();
                return fail ? WorkerJobResult.fail(name, "boom") : WorkerJobResult.ok(name, "done");
            }
        };
    }

    @Test
    void drainRunsEachQueuedJobThroughItsHandlerAndAcks() {
        AtomicInteger runs = new AtomicInteger();
        InMemoryJobQueueDef queue = new InMemoryJobQueueDef();
        JobQueueExecution exec = new JobQueueExecution(
                List.of(handler("leave-accrual", runs, false)), queue, 3);

        exec.enqueue("leave-accrual", "manual", "tenant-1");
        exec.enqueue("leave-accrual", "manual", "tenant-1");
        int ran = exec.drain();

        assertEquals(2, ran);
        assertEquals(2, runs.get());
        assertEquals(0L, queue.depths().get("pending"));
        assertTrue(exec.getLastRun().orElseThrow().result().success());
    }

    @Test
    void jobForSuspendedTenantIsSkippedWithoutRunningTheHandler() {
        AtomicInteger runs = new AtomicInteger();
        InMemoryJobQueueDef queue = new InMemoryJobQueueDef();
        com.workzenhr.platform.tenant.TenantRegistryPort registry =
                mock(com.workzenhr.platform.tenant.TenantRegistryPort.class);
        when(registry.statusById("tenant-suspended"))
                .thenReturn(java.util.Optional.of("SUSPENDED"));
        when(registry.statusById("tenant-live")).thenReturn(java.util.Optional.of("ACTIVE"));
        JobQueueExecution exec = new JobQueueExecution(
                List.of(handler("leave-accrual", runs, false)), queue, 3, registry);

        exec.enqueue("leave-accrual", "manual", "tenant-suspended");
        exec.enqueue("leave-accrual", "manual", "tenant-live");
        exec.drain();

        assertEquals(1, runs.get(), "only the ACTIVE tenant's job ran");
        assertEquals(0L, queue.depths().get("pending"), "the skipped job is acked, not retried");
        assertTrue(exec.getLastRun().orElseThrow().result().success());
    }

    @Test
    void globalJobBypassesTheTenantCheck() {
        AtomicInteger runs = new AtomicInteger();
        InMemoryJobQueueDef queue = new InMemoryJobQueueDef();
        com.workzenhr.platform.tenant.TenantRegistryPort registry =
                mock(com.workzenhr.platform.tenant.TenantRegistryPort.class);
        when(registry.statusById(anyString())).thenReturn(java.util.Optional.of("SUSPENDED"));
        JobQueueExecution exec = new JobQueueExecution(
                List.of(handler("daily-ops", runs, false)), queue, 3, registry);

        exec.enqueue("daily-ops", "scheduled", null);
        exec.drain();

        assertEquals(1, runs.get());
    }

    @Test
    void failingHandlerIsRetriedThenDeadLetteredAfterMaxAttempts() {
        AtomicInteger runs = new AtomicInteger();
        InMemoryJobQueueDef queue = new InMemoryJobQueueDef();
        JobQueueExecution exec = new JobQueueExecution(
                List.of(handler("broken", runs, true)), queue, 2);

        exec.enqueue("broken", "manual", "tenant-1");
        exec.drain();                 // attempt 1 -> requeued
        assertEquals(1, runs.get());
        assertEquals(1L, queue.depths().get("pending"));

        exec.drain();                 // attempt 2 -> dead-lettered
        assertEquals(2, runs.get());
        assertEquals(1L, queue.depths().get("dead"));
        assertFalse(exec.getLastRun().orElseThrow().result().success());
    }

    @Test
    void unknownHandlerIsDeadLetteredNotNullSilentlyAcked() {
        InMemoryJobQueueDef queue = new InMemoryJobQueueDef();
        JobQueueExecution exec = new JobQueueExecution(List.of(), queue, 1);

        exec.enqueue("ghost-job", "manual", "tenant-1");
        exec.drain();

        assertEquals(1L, queue.depths().get("dead"));
        assertEquals("ghost-job", queue.deadLetters(1).get(0).jobName());
    }

    @Test
    void throwingHandlerBecomesFailureResult() {
        WorkerJobPort throwing = new WorkerJobPort() {
            @Override public String jobName() { return "explodes"; }
            @Override public WorkerJobResult run(WorkerJobContext ctx) {
                throw new IllegalStateException("kaboom");
            }
        };
        InMemoryJobQueueDef queue = new InMemoryJobQueueDef();
        JobQueueExecution exec = new JobQueueExecution(List.of(throwing), queue, 1);

        exec.enqueue("explodes", "manual", "tenant-1");
        exec.drain();

        JobQueueExecution.LastQueuedRun last = exec.getLastRun().orElseThrow();
        assertFalse(last.result().success());
        assertTrue(last.result().message().contains("kaboom"));
        assertEquals(1L, queue.depths().get("dead"));
    }

    @Test
    void enqueueIsVisibleToConsumer() {
        JobQueueExecution exec = new JobQueueExecution(List.of(), new InMemoryJobQueueDef(), 1);
        JobQueuePort.JobEnvelope job = exec.enqueue("anything", "api", "tenant-1");
        assertNotNull(job.id());
        assertNotNull(exec.workerId());
    }

    /** Test-local queue: the in-memory port impl lives in the same package. */
    private static final class InMemoryJobQueueDef extends InMemoryJobQueue {
    }
}
