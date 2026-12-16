package com.workzenhr.platform.worker.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable invocation context handed to every {@link WorkerJobPort} run.
 *
 * <p>Master prompt §14 requires every background job to carry a system
 * identity, a correlation ID and (where applicable) an idempotency key so
 * runs are traceable across tenants and handlers. This wave carries the
 * trigger, start time and correlation ID; per-tenant fan-out and
 * idempotency keys are added by handlers when they land (see
 * {@link WorkerJobPort}).
 *
 * @param trigger       what fired this run, e.g. {@code "scheduled"} or {@code "manual"}
 * @param startedAt     when the run started
 * @param correlationId correlation ID propagated to every handler in the run
 */
public record WorkerJobContext(String trigger, Instant startedAt, String correlationId) {

    public WorkerJobContext {
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        if (trigger == null || trigger.isBlank()) {
            throw new IllegalArgumentException("trigger must not be null or blank");
        }
        if (correlationId == null || correlationId.isBlank()) {
            throw new IllegalArgumentException("correlationId must not be null or blank");
        }
        trigger = trigger.trim();
        correlationId = correlationId.trim();
    }

    /** Context for a scheduler-fired run at {@code startedAt} with a fresh correlation ID. */
    public static WorkerJobContext scheduled(Instant startedAt) {
        return new WorkerJobContext("scheduled", startedAt, UUID.randomUUID().toString());
    }
}
