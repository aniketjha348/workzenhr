package com.workzenhr.platform.worker.application;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain-unit tests for {@link DailyOpsJob} orchestration using fake leaf
 * {@link WorkerJobPort} handlers (no Spring context — handlers are
 * constructed directly, exactly as a business module bean would be
 * collected via {@code List<WorkerJobPort>} injection).
 */
class DailyOpsJobTest {

    /** Fake leaf handler recording invocations; optionally throws or returns null. */
    private static final class RecordingJob implements WorkerJobPort {
        private final String name;
        private final RuntimeException failure;
        private final boolean returnNull;
        private int invocations;
        private List<WorkerJobContext> contexts = new ArrayList<>();

        private RecordingJob(String name) {
            this(name, null, false);
        }

        private RecordingJob(String name, RuntimeException failure, boolean returnNull) {
            this.name = name;
            this.failure = failure;
            this.returnNull = returnNull;
        }

        @Override
        public String jobName() {
            return name;
        }

        @Override
        public WorkerJobResult run(WorkerJobContext ctx) {
            invocations++;
            contexts.add(ctx);
            if (failure != null) {
                throw failure;
            }
            return returnNull ? null : WorkerJobResult.ok(name, name + " done");
        }
    }

    private static WorkerJobContext ctx() {
        return new WorkerJobContext("test", Instant.now(), "corr-test-1");
    }

    @Test
    void runsAllHandlersAndCollectsSummary() {
        RecordingJob first = new RecordingJob("leave-accrual");
        RecordingJob second = new RecordingJob("attendance-aggregation");
        DailyOpsJob job = new DailyOpsJob(List.of(first, second));
        WorkerJobContext ctx = ctx();

        DailyOpsSummary summary = job.runDailyOps(ctx);

        assertEquals(1, first.invocations);
        assertEquals(1, second.invocations);
        assertEquals(List.of(ctx), first.contexts);
        assertEquals(List.of(ctx), second.contexts);
        assertEquals(2, summary.jobResults().size());
        assertEquals("leave-accrual", summary.jobResults().get(0).jobName());
        assertEquals("attendance-aggregation", summary.jobResults().get(1).jobName());
        assertTrue(summary.allSucceeded());
        assertEquals(ctx.startedAt(), summary.startedAt());
        assertFalse(summary.finishedAt().isBefore(summary.startedAt()));
        assertEquals(summary, job.getLastSummary().orElseThrow());
    }

    @Test
    void aggregateResultIsOkWhenAllHandlersSucceed() {
        DailyOpsJob job = new DailyOpsJob(List.of(new RecordingJob("a"), new RecordingJob("b")));

        WorkerJobResult result = job.run(ctx());

        assertEquals("daily-ops", result.jobName());
        assertTrue(result.success());
        assertEquals("all 2 handler(s) succeeded", result.message());
    }

    @Test
    void throwingHandlerDoesNotStopRemainingHandlers() {
        RecordingJob broken = new RecordingJob("broken", new IllegalStateException("boom"), false);
        RecordingJob healthy = new RecordingJob("healthy");
        DailyOpsJob job = new DailyOpsJob(List.of(broken, healthy));

        DailyOpsSummary summary = job.runDailyOps(ctx());

        assertEquals(1, broken.invocations);
        assertEquals(1, healthy.invocations);
        assertEquals(2, summary.jobResults().size());
        WorkerJobResult brokenResult = summary.jobResults().get(0);
        assertEquals("broken", brokenResult.jobName());
        assertFalse(brokenResult.success());
        assertTrue(brokenResult.message().contains("boom"), brokenResult.message());
        assertTrue(summary.jobResults().get(1).success());
        assertFalse(summary.allSucceeded());
        assertEquals(1, summary.failureCount());
    }

    @Test
    void aggregateResultFailsNamingFailedHandlers() {
        RecordingJob broken = new RecordingJob("broken", new IllegalStateException("boom"), false);
        DailyOpsJob job = new DailyOpsJob(List.of(broken, new RecordingJob("healthy")));

        WorkerJobResult result = job.run(ctx());

        assertEquals("daily-ops", result.jobName());
        assertFalse(result.success());
        assertEquals("1 of 2 handler(s) failed: broken", result.message());
    }

    @Test
    void nullReturningHandlerIsRecordedAsFailureAndOthersStillRun() {
        RecordingJob nullJob = new RecordingJob("null-job", null, true);
        RecordingJob healthy = new RecordingJob("healthy");
        DailyOpsJob job = new DailyOpsJob(List.of(nullJob, healthy));

        DailyOpsSummary summary = job.runDailyOps(ctx());

        assertEquals(1, healthy.invocations);
        assertFalse(summary.jobResults().get(0).success());
        assertEquals("handler returned null result", summary.jobResults().get(0).message());
        assertTrue(summary.jobResults().get(1).success());
    }

    @Test
    void noHandlersIsHonestNoOpSuccess() {
        DailyOpsJob job = new DailyOpsJob(List.of());

        assertTrue(job.getLastSummary().isEmpty());

        WorkerJobResult result = job.run(ctx());

        assertTrue(result.success());
        assertEquals("daily-ops", result.jobName());
        assertEquals("no handlers registered", result.message());
        DailyOpsSummary summary = job.getLastSummary().orElseThrow();
        assertTrue(summary.jobResults().isEmpty());
        assertTrue(summary.allSucceeded());
    }

    @Test
    void nullHandlerListTreatedAsEmpty() {
        DailyOpsJob job = new DailyOpsJob(null);

        WorkerJobResult result = job.run(ctx());

        assertTrue(result.success());
        assertEquals("no handlers registered", result.message());
    }

    @Test
    void orchestratorInstancesAreNeverInvokedAsHandlers() {
        // Recursion guard: a DailyOpsJob in the handler list (e.g. via List
        // self-injection) must be skipped, its own handlers must not run.
        RecordingJob leaf = new RecordingJob("leaf");
        DailyOpsJob inner = new DailyOpsJob(List.of(leaf));
        RecordingJob other = new RecordingJob("other");
        DailyOpsJob job = new DailyOpsJob(List.of(inner, other));

        WorkerJobResult result = job.run(ctx());

        assertTrue(result.success());
        assertEquals(0, leaf.invocations);
        assertEquals(1, other.invocations);
    }

    @Test
    void jobNameIsDailyOps() {
        assertEquals("daily-ops", new DailyOpsJob(List.of()).jobName());
    }
}
