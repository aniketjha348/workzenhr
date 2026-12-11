package com.workzenhr.platform.worker.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Daily-ops orchestrator (master prompt §14, TS {@code daily-ops} port):
 * the single scheduled entry point that runs every registered
 * {@link WorkerJobPort} handler bean once, in bean order, and aggregates
 * the per-handler results into a {@link DailyOpsSummary}.
 *
 * <p>Registration model: handlers are ordinary leaf beans implementing
 * {@link WorkerJobPort} with their own {@code jobName()}; this orchestrator
 * is constructed with the injected {@code List<WorkerJobPort>} of all such
 * beans (<b>excluding itself</b> — orchestrator instances are never invoked
 * as sub-handlers, so the aggregator cannot recurse however the bean graph
 * is wired, including {@code List} self-injection). Declaring a handler
 * bean in a business module is the complete registration step.
 *
 * <p>Failure isolation: a handler throwing a {@link RuntimeException} (or
 * returning {@code null}) is recorded as a failed {@link WorkerJobResult}
 * and the remaining handlers still run. Exceptions are never propagated to
 * the scheduler, so one broken job cannot suppress the rest of the daily
 * batch; operators see it via the aggregate result and the summary.
 *
 * <p>No handlers: an honest no-op — success with message
 * {@code "no handlers registered"}, logged at WARN. This is the correct
 * state until the first business-module handler lands (next wave).
 *
 * <p>The most recent summary is retained in an {@link AtomicReference}
 * ({@link #getLastSummary()}) so the scheduler can store it as the last
 * run without re-executing handlers. Runs are expected to be sequential
 * (the scheduler is not {@code @Async} this wave).
 */
@Component
public class DailyOpsJob implements WorkerJobPort {

    /** Job name of the aggregate result returned by {@link #run(WorkerJobContext)}. */
    public static final String JOB_NAME = "daily-ops";

    private static final Logger log = LoggerFactory.getLogger(DailyOpsJob.class);

    private final List<WorkerJobPort> handlers;
    private final AtomicReference<DailyOpsSummary> lastSummary = new AtomicReference<>();

    /**
     * @param handlers all {@link WorkerJobPort} beans (null entries dropped;
     *                 {@code null} list treated as no handlers)
     */
    public DailyOpsJob(List<WorkerJobPort> handlers) {
        this.handlers = handlers == null
                ? List.of()
                : handlers.stream().filter(Objects::nonNull).toList();
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        DailyOpsSummary summary = runDailyOps(ctx);
        if (summary.jobResults().isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no handlers registered", summary.finishedAt());
        }
        long failed = summary.failureCount();
        if (failed == 0) {
            return WorkerJobResult.ok(
                    JOB_NAME,
                    "all " + summary.jobResults().size() + " handler(s) succeeded",
                    summary.finishedAt());
        }
        String failedNames = summary.jobResults().stream()
                .filter(result -> !result.success())
                .map(WorkerJobResult::jobName)
                .collect(Collectors.joining(", "));
        return WorkerJobResult.fail(
                JOB_NAME,
                failed + " of " + summary.jobResults().size() + " handler(s) failed: " + failedNames,
                summary.finishedAt());
    }

    /**
     * Run every leaf handler once and return the collected summary.
     * Per-handler failures are captured as failed results, never thrown.
     */
    public DailyOpsSummary runDailyOps(WorkerJobContext ctx) {
        Objects.requireNonNull(ctx, "ctx must not be null");
        List<WorkerJobPort> leafHandlers = handlers.stream()
                .filter(handler -> handler != this && !(handler instanceof DailyOpsJob))
                .toList();
        if (leafHandlers.isEmpty()) {
            log.warn("daily-ops run (correlationId={}): no handlers registered — no-op",
                    ctx.correlationId());
        }

        List<WorkerJobResult> results = new ArrayList<>(leafHandlers.size());
        for (WorkerJobPort handler : leafHandlers) {
            String name = safeJobName(handler);
            try {
                WorkerJobResult result = handler.run(ctx);
                if (result == null) {
                    log.error("daily-ops handler {} returned null result (correlationId={})",
                            name, ctx.correlationId());
                    results.add(WorkerJobResult.fail(name, "handler returned null result", Instant.now()));
                } else {
                    results.add(result);
                }
            } catch (RuntimeException e) {
                log.error("daily-ops handler {} failed (correlationId={})",
                        name, ctx.correlationId(), e);
                results.add(WorkerJobResult.fail(name, failureMessage(e), Instant.now()));
            }
        }

        DailyOpsSummary summary = new DailyOpsSummary(results, ctx.startedAt(), Instant.now());
        lastSummary.set(summary);
        log.info("daily-ops finished: {} handler(s), {} succeeded, {} failed (correlationId={})",
                summary.jobResults().size(), summary.successCount(), summary.failureCount(),
                ctx.correlationId());
        return summary;
    }

    /** Summary of the most recent run, if any has completed. */
    public Optional<DailyOpsSummary> getLastSummary() {
        return Optional.ofNullable(lastSummary.get());
    }

    private static String safeJobName(WorkerJobPort handler) {
        try {
            String name = handler.jobName();
            if (name != null && !name.isBlank()) {
                return name.trim();
            }
        } catch (RuntimeException ignored) {
            // fall through to the class-name fallback below
        }
        return handler.getClass().getSimpleName();
    }

    private static String failureMessage(RuntimeException e) {
        String detail = e.getMessage();
        return detail == null || detail.isBlank()
                ? e.getClass().getSimpleName()
                : e.getClass().getSimpleName() + ": " + detail;
    }
}
