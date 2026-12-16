package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.DailyOpsSummary;
import com.workzenhr.platform.worker.application.WorkerJobResult;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable record of the most recent scheduled daily-ops run, retained by
 * {@link WorkerScheduler}. All components are always present: when the
 * orchestrator itself throws, the scheduler synthesizes a failed aggregate
 * {@link WorkerJobResult} and an empty {@link DailyOpsSummary} so operators
 * can always inspect what happened.
 *
 * @param summary    per-handler summary of the run (empty results when the
 *                   orchestrator failed before producing one)
 * @param result     aggregate result returned via the {@code WorkerJobPort}
 *                   (failed result synthesized by the scheduler on a
 *                   catastrophic orchestrator failure)
 * @param startedAt  when the scheduled run started
 * @param trigger    what fired the run, e.g. {@code "scheduled"}
 */
public record LastWorkerRun(
        DailyOpsSummary summary, WorkerJobResult result, Instant startedAt, String trigger) {

    public LastWorkerRun {
        Objects.requireNonNull(summary, "summary must not be null");
        Objects.requireNonNull(result, "result must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        if (trigger == null || trigger.isBlank()) {
            throw new IllegalArgumentException("trigger must not be null or blank");
        }
        trigger = trigger.trim();
    }

    /** True when the aggregate daily-ops result succeeded. */
    public boolean success() {
        return result.success();
    }
}
