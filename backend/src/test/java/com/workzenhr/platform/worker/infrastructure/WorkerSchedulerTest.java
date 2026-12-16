package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.DailyOpsJob;
import com.workzenhr.platform.worker.application.DailyOpsSummary;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain-unit tests for {@link WorkerScheduler} with a mocked
 * {@link DailyOpsJob} (a non-final class, so Mockito can mock it directly;
 * the scheduler depends on the concrete orchestrator bean).
 */
class WorkerSchedulerTest {

    private final DailyOpsJob dailyOpsJob = mock(DailyOpsJob.class);
    private final WorkerScheduler scheduler = new WorkerScheduler(dailyOpsJob);

    private static DailyOpsSummary summaryWith(WorkerJobResult... results) {
        Instant startedAt = Instant.parse("2026-12-09T02:00:00Z");
        return new DailyOpsSummary(List.of(results), startedAt, startedAt.plusSeconds(5));
    }

    @Test
    void lastRunEmptyBeforeFirstFiring() {
        assertTrue(scheduler.getLastRun().isEmpty());
    }

    @Test
    void storesSuccessfulLastRunWithSummary() {
        WorkerJobResult handlerResult = WorkerJobResult.ok("leave-accrual", "posted 3");
        DailyOpsSummary summary = summaryWith(handlerResult);
        WorkerJobResult aggregate = WorkerJobResult.ok("daily-ops", "all 1 handler(s) succeeded");
        when(dailyOpsJob.run(any(WorkerJobContext.class))).thenReturn(aggregate);
        when(dailyOpsJob.getLastSummary()).thenReturn(Optional.of(summary));

        scheduler.runDailyOps();

        LastWorkerRun lastRun = scheduler.getLastRun().orElseThrow();
        assertTrue(lastRun.success());
        assertEquals(aggregate, lastRun.result());
        assertEquals(summary, lastRun.summary());
        assertEquals("scheduled", lastRun.trigger());
        assertNotNull(lastRun.startedAt());
    }

    @Test
    void passesScheduledContextWithCorrelationIdToPort() {
        when(dailyOpsJob.run(any(WorkerJobContext.class)))
                .thenReturn(WorkerJobResult.ok("daily-ops", "no handlers registered"));
        when(dailyOpsJob.getLastSummary())
                .thenReturn(Optional.of(summaryWith()));
        Instant before = Instant.now();

        scheduler.runDailyOps();

        ArgumentCaptor<WorkerJobContext> captor = ArgumentCaptor.forClass(WorkerJobContext.class);
        verify(dailyOpsJob).run(captor.capture());
        WorkerJobContext ctx = captor.getValue();
        assertEquals("scheduled", ctx.trigger());
        assertNotNull(ctx.correlationId());
        assertFalse(ctx.correlationId().isBlank());
        assertFalse(ctx.startedAt().isBefore(before));
    }

    @Test
    void aggregateFailurePreservesPerHandlerSummary() {
        WorkerJobResult handlerResult = WorkerJobResult.fail("broken", "IllegalStateException: boom");
        DailyOpsSummary summary = summaryWith(handlerResult);
        WorkerJobResult aggregate = WorkerJobResult.fail(
                "daily-ops", "1 of 1 handler(s) failed: broken");
        when(dailyOpsJob.run(any(WorkerJobContext.class))).thenReturn(aggregate);
        when(dailyOpsJob.getLastSummary()).thenReturn(Optional.of(summary));

        scheduler.runDailyOps();

        LastWorkerRun lastRun = scheduler.getLastRun().orElseThrow();
        assertFalse(lastRun.success());
        assertEquals(summary, lastRun.summary());
        assertEquals(1, lastRun.summary().failureCount());
    }

    @Test
    void survivesCatastrophicOrchestratorFailure() {
        when(dailyOpsJob.run(any(WorkerJobContext.class)))
                .thenThrow(new IllegalStateException("boom"));

        // Must not propagate: a failed firing cannot kill the scheduler thread.
        scheduler.runDailyOps();

        LastWorkerRun lastRun = scheduler.getLastRun().orElseThrow();
        assertFalse(lastRun.success());
        assertEquals("daily-ops", lastRun.result().jobName());
        assertTrue(lastRun.result().message().contains("boom"), lastRun.result().message());
        assertTrue(lastRun.summary().jobResults().isEmpty());
        assertEquals(lastRun.startedAt(), lastRun.summary().startedAt());
    }
}
