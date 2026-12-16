package com.workzenhr.platform.worker.application;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Immutable summary of one daily-ops run: the per-handler results plus the
 * run window. Produced by {@link DailyOpsJob#runDailyOps(WorkerJobContext)}
 * and retained by {@code WorkerScheduler} as the last-run record.
 *
 * @param jobResults per-handler results in handler execution order
 *                   (defensively copied, never {@code null})
 * @param startedAt  when the run started
 * @param finishedAt when the run finished
 */
public record DailyOpsSummary(List<WorkerJobResult> jobResults, Instant startedAt, Instant finishedAt) {

    public DailyOpsSummary {
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        Objects.requireNonNull(finishedAt, "finishedAt must not be null");
        jobResults = jobResults == null ? List.of() : List.copyOf(jobResults);
    }

    /** True when no handler failed (vacuously true for a no-handler run). */
    public boolean allSucceeded() {
        return failureCount() == 0;
    }

    public long successCount() {
        return jobResults.stream().filter(WorkerJobResult::success).count();
    }

    public long failureCount() {
        return jobResults.stream().filter(result -> !result.success()).count();
    }
}
