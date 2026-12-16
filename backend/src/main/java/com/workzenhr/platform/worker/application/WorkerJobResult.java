package com.workzenhr.platform.worker.application;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable outcome of one worker job (or of the daily-ops aggregate).
 *
 * @param jobName    name of the job that produced this result,
 *                   as reported by {@link WorkerJobPort#jobName()}
 * @param success    whether the job completed without failure
 * @param message    human-readable detail (counts, failure reason);
 *                   never {@code null}, empty when there is nothing to add
 * @param finishedAt when the job finished
 */
public record WorkerJobResult(String jobName, boolean success, String message, Instant finishedAt) {

    public WorkerJobResult {
        Objects.requireNonNull(finishedAt, "finishedAt must not be null");
        if (jobName == null || jobName.isBlank()) {
            throw new IllegalArgumentException("jobName must not be null or blank");
        }
        jobName = jobName.trim();
        message = message == null ? "" : message.trim();
    }

    /** Success result finished at {@code finishedAt}. */
    public static WorkerJobResult ok(String jobName, String message, Instant finishedAt) {
        return new WorkerJobResult(jobName, true, message, finishedAt);
    }

    /** Success result finished now. */
    public static WorkerJobResult ok(String jobName, String message) {
        return ok(jobName, message, Instant.now());
    }

    /** Failure result finished at {@code finishedAt}. */
    public static WorkerJobResult fail(String jobName, String message, Instant finishedAt) {
        return new WorkerJobResult(jobName, false, message, finishedAt);
    }

    /** Failure result finished now. */
    public static WorkerJobResult fail(String jobName, String message) {
        return fail(jobName, message, Instant.now());
    }
}
