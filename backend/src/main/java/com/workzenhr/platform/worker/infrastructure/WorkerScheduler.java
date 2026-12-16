package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.DailyOpsJob;
import com.workzenhr.platform.worker.application.DailyOpsSummary;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Cron trigger for the daily-ops batch (master prompt §14).
 *
 * <p>The schedule is the single source of truth in configuration:
 * {@code workzenhr.worker.daily-ops-cron} in {@code application.yml},
 * overridable via the {@code WORKZENHR_DAILY_OPS_CRON} environment
 * variable. The matching default below ({@code 0 0 2 * * *} — daily at
 * 02:00 server time) applies only when the property is absent entirely
 * (e.g. a profile that sets no worker keys).
 *
 * <p>Each firing invokes {@link DailyOpsJob} through the
 * {@code WorkerJobPort} interface ({@code run(ctx)}), then reads back the
 * {@link DailyOpsSummary} the orchestrator retained for that run and stores
 * both as a {@link LastWorkerRun} in an {@link AtomicReference}, exposed
 * via {@link #getLastRun()}. Per-handler failures never reach this class
 * (the orchestrator converts them to failed results); only a catastrophic
 * orchestrator failure lands in the {@code catch} block, which records a
 * failed last run instead of propagating, so the scheduler thread survives
 * and the next firing still happens.
 *
 * <p>Deliberately <b>not</b> {@code @Async} this wave: runs execute
 * sequentially on the scheduling thread. Async execution, per-job timeouts
 * and concurrency limits (§14) arrive with the queue/outbox wave; until
 * then the stored-summary read-back assumes non-overlapping runs (Spring's
 * default scheduling pool is single-threaded).
 */
@Component
public class WorkerScheduler {

    private static final Logger log = LoggerFactory.getLogger(WorkerScheduler.class);

    private final DailyOpsJob dailyOpsJob;
    private final AtomicReference<LastWorkerRun> lastRun = new AtomicReference<>();

    public WorkerScheduler(DailyOpsJob dailyOpsJob) {
        this.dailyOpsJob = Objects.requireNonNull(dailyOpsJob, "dailyOpsJob must not be null");
    }

    @Scheduled(cron = "${workzenhr.worker.daily-ops-cron:0 0 2 * * *}")
    public void runDailyOps() {
        Instant startedAt = Instant.now();
        WorkerJobContext ctx = WorkerJobContext.scheduled(startedAt);
        WorkerJobResult result;
        DailyOpsSummary summary;
        try {
            result = dailyOpsJob.run(ctx);
            if (result == null) {
                log.error("daily-ops returned no result (correlationId={})", ctx.correlationId());
                result = WorkerJobResult.fail(
                        DailyOpsJob.JOB_NAME, "daily-ops returned no result", Instant.now());
                summary = new DailyOpsSummary(List.of(), startedAt, result.finishedAt());
            } else {
                // `result` is reassigned above, so capture the completed value for the lambda.
                WorkerJobResult completedResult = result;
                summary = dailyOpsJob.getLastSummary()
                        .orElseGet(() -> {
                            log.warn("daily-ops returned a result without a summary "
                                    + "(correlationId={})", ctx.correlationId());
                            return new DailyOpsSummary(
                                    List.of(completedResult), ctx.startedAt(), completedResult.finishedAt());
                        });
            }
        } catch (RuntimeException e) {
            // Catastrophic orchestrator failure: record a failed last run and
            // swallow, so this firing cannot kill the scheduling thread.
            log.error("daily-ops scheduled run failed (correlationId={})", ctx.correlationId(), e);
            Instant finishedAt = Instant.now();
            String detail = e.getMessage() == null || e.getMessage().isBlank()
                    ? e.getClass().getSimpleName()
                    : e.getClass().getSimpleName() + ": " + e.getMessage();
            result = WorkerJobResult.fail(DailyOpsJob.JOB_NAME, "daily-ops failed: " + detail, finishedAt);
            summary = new DailyOpsSummary(List.of(), startedAt, finishedAt);
        }

        LastWorkerRun run = new LastWorkerRun(summary, result, startedAt, ctx.trigger());
        lastRun.set(run);
        log.info("daily-ops scheduled run finished: success={}, {} handler result(s) "
                        + "(correlationId={})",
                result.success(), summary.jobResults().size(), ctx.correlationId());
    }

    /** The most recent scheduled run, if one has fired. */
    public Optional<LastWorkerRun> getLastRun() {
        return Optional.ofNullable(lastRun.get());
    }
}
