package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.JobQueuePort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.net.InetAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Queue consumer for {@link WorkerJobPort} handlers (master prompt §14).
 *
 * <p>Complements, rather than replaces, the cron scheduler: the scheduler
 * triggers the daily batch in-process, while a queued job survives a restart,
 * is claimed by exactly one worker across instances, retries a bounded number
 * of times, and lands on the dead-letter channel when it keeps failing.
 *
 * <p><b>Where jobs come from:</b> any code path that has an
 * {@link JobQueuePort} can {@code enqueue("leave-accrual", "manual")}. This
 * consumer resolves the handler bean by {@link WorkerJobPort#jobName()},
 * runs it with a queue-triggered {@link WorkerJobContext}, acks on success,
 * and nacks on failure so the retry/dead-letter policy applies.
 *
 * <p><b>Redis is optional:</b> a {@link RedisJobQueue} is used when
 * {@code StringRedisTemplate} is present; otherwise an
 * {@link InMemoryJobQueue} keeps the contract working in tests and on a
 * single local process. The queue is backed by Redis in deploy (one
 * {@code redis} container shared by every backend replica).
 *
 * <p>A worker id is stable per JVM (host + random suffix) so
 * {@link JobQueuePort#recoverStalled} can return jobs stranded by a previous
 * crash of this same process on startup.
 */
@Component
public class JobQueueExecution {

    private static final Logger log = LoggerFactory.getLogger(JobQueueExecution.class);

    /** Cron for the queue poll; disabled by setting an empty string (tests). */
    private static final String DEFAULT_POLL_CRON = "*/5 * * * * *";

    private final Map<String, WorkerJobPort> handlers;
    private final JobQueuePort queue;
    /** Tenant-state source for the ACTIVE re-check; null in unit tests (check skipped). */
    private final com.workzenhr.platform.tenant.TenantRegistryPort tenantRegistry;
    private final int maxAttempts;
    private final String workerId;
    private final ExecutorService singleRun = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "job-queue-drain");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean draining = new AtomicBoolean(false);
    private final AtomicReference<LastQueuedRun> lastRun = new AtomicReference<>();
    private final long recoveryIntervalNanos;
    private final java.util.concurrent.atomic.AtomicLong lastRecoveryScan =
            new java.util.concurrent.atomic.AtomicLong(0L);

    @org.springframework.beans.factory.annotation.Autowired
    public JobQueueExecution(List<WorkerJobPort> handlers,
                             ObjectProvider<StringRedisTemplate> redisProvider,
                             com.workzenhr.platform.tenant.TenantRegistryPort tenantRegistry,
                             @Value("${workzenhr.worker.queue.max-attempts:3}") int maxAttempts) {
        this(handlers, buildQueue(redisProvider), maxAttempts, tenantRegistry);
    }

    /** Embedded construction without a tenant registry (tenant check skipped). */
    JobQueueExecution(List<WorkerJobPort> handlers, JobQueuePort queue, int maxAttempts) {
        this(handlers, queue, maxAttempts, null);
    }

    /** Test/embedding constructor with an explicit queue and tenant-state source. */
    JobQueueExecution(List<WorkerJobPort> handlers, JobQueuePort queue, int maxAttempts,
                      com.workzenhr.platform.tenant.TenantRegistryPort tenantRegistry) {
        this.tenantRegistry = tenantRegistry;
        this.queue = queue == null ? new InMemoryJobQueue() : queue;
        this.handlers = (handlers == null ? List.<WorkerJobPort>of() : handlers).stream()
                .collect(Collectors.toUnmodifiableMap(WorkerJobPort::jobName, h -> h, (a, b) -> a));
        this.maxAttempts = Math.max(maxAttempts, 1);
        this.workerId = newWorkerId();
        this.recoveryIntervalNanos = Math.max(java.time.Duration.ofSeconds(30).toNanos(),
                this.queue.stallTimeout() == null ? java.time.Duration.ofMinutes(15).toNanos() / 2
                        : this.queue.stallTimeout().toNanos() / 2);
        // Recover jobs stranded by a crash of this previous instance (same
        // worker id) and by any other dead process (claim older than the
        // stall timeout). The second call is what makes deploys/restarts safe:
        // worker ids are random per JVM, so the old process's id is unknown.
        try {
            int recovered = this.queue.recoverStalled(workerId);
            recovered += this.queue.recoverAbandoned();
            if (recovered > 0) {
                log.warn("job-queue recovered {} stalled job(s) for worker {}", recovered, workerId);
            }
            lastRecoveryScan.set(System.nanoTime());
        } catch (RuntimeException e) {
            log.warn("job-queue startup recovery skipped: {}", e.getMessage());
        }
    }

    /** Polls the queue on the configured cron; at most one drain runs at a time. */
    @Scheduled(cron = "${workzenhr.worker.queue.poll-cron:" + DEFAULT_POLL_CRON + "}")
    public void poll() {
        if (!draining.compareAndSet(false, true)) {
            return; // previous drain still running
        }
        singleRun.execute(() -> {
            try {
                try {
                    recoverAbandonedPeriodically();
                    drain();
                } catch (RuntimeException e) {
                    log.warn("job-queue drain skipped: {}", e.getMessage());
                }
            } finally {
                draining.set(false);
            }
        });
    }

    /**
     * Claims and runs the jobs that were pending when the pass started.
     *
     * <p>A bounded budget (the starting pending depth) prevents a failing job
     * from being retried in a tight loop: a nacked job is re-queued at the
     * tail and retried on the next poll, so retries are spaced by the poll
     * interval rather than hammering the failing dependency back-to-back.
     *
     * @return how many jobs ran in this pass
     */
    public int drain() {
        int ran = 0;
        long pendingAtStart = queue.depths().getOrDefault("pending", 0L);
        for (long budget = pendingAtStart; budget > 0; budget--) {
            JobQueuePort.JobEnvelope job = queue.reserve(workerId);
            if (job == null) {
                break;
            }
            WorkerJobResult result = execute(job);
            if (result.success()) {
                queue.ack(workerId, job);
            } else {
                boolean requeued = queue.nack(workerId, job, maxAttempts);
                if (!requeued) {
                    log.error("job-queue dead-lettered job '{}' after {} attempt(s): {}",
                            job.jobName(), job.attempts() + 1, result.message());
                }
            }
            lastRun.set(new LastQueuedRun(job, result, Instant.now()));
            ran++;
        }
        return ran;
    }

    /**
     * Enqueues work for a handler on behalf of {@code tenantId}, so business
     * modules never depend on the queue impl.
     */
    public JobQueuePort.JobEnvelope enqueue(String jobName, String trigger, String tenantId) {
        return queue.enqueue(jobName, trigger, tenantId);
    }

    /** Periodically returns jobs abandoned by dead workers to the pending list. */
    private void recoverAbandonedPeriodically() {
        long now = System.nanoTime();
        long last = lastRecoveryScan.get();
        if (now - last >= recoveryIntervalNanos && lastRecoveryScan.compareAndSet(last, now)) {
            try {
                int recovered = queue.recoverAbandoned();
                if (recovered > 0) {
                    log.warn("job-queue recovered {} abandoned job(s)", recovered);
                }
            } catch (RuntimeException e) {
                log.warn("job-queue abandoned-job recovery failed: {}", e.getMessage());
            }
        }
    }

    public JobQueuePort queue() {
        return queue;
    }

    public String workerId() {
        return workerId;
    }

    /** The most recent job processed from the queue, if any. */
    public Optional<LastQueuedRun> getLastRun() {
        return Optional.ofNullable(lastRun.get());
    }

    /** Result of one queued job execution. */
    public record LastQueuedRun(JobQueuePort.JobEnvelope job, WorkerJobResult result, Instant finishedAt) {
    }

    private WorkerJobResult execute(JobQueuePort.JobEnvelope job) {
        WorkerJobPort handler = handlers.get(job.jobName());
        if (handler == null) {
            // Unknown handler: acking would hide a misconfiguration; fail it so
            // the dead-letter channel records the job name for operators.
            return WorkerJobResult.fail(job.jobName(), "no handler registered for this job");
        }
        // A tenant job is dropped when its workspace is no longer ACTIVE: a
        // suspended or deleted tenant must not keep consuming background work.
        if (job.tenantId() != null && tenantNotActive(job.tenantId())) {
            return WorkerJobResult.ok(job.jobName(),
                    "skipped: tenant " + job.tenantId() + " is not active");
        }
        WorkerJobContext ctx = new WorkerJobContext("queue", Instant.now(), job.id());
        try {
            WorkerJobResult result = handler.run(ctx);
            return result == null
                    ? WorkerJobResult.fail(job.jobName(), "handler returned no result")
                    : result;
        } catch (RuntimeException e) {
            return WorkerJobResult.fail(job.jobName(),
                    e.getClass().getSimpleName() + ": " + (e.getMessage() == null ? "" : e.getMessage()));
        }
    }

    private static JobQueuePort buildQueue(ObjectProvider<StringRedisTemplate> redisProvider) {
        StringRedisTemplate template = redisProvider == null ? null : redisProvider.getIfAvailable();
        if (template == null) {
            return new InMemoryJobQueue();
        }
        // Fail-soft: if connecting to Redis fails at wiring time, the process
        // still starts and the queue runs in-memory (documented trade-off).
        try {
            return new RedisJobQueue(template, java.time.Duration.ofMinutes(15));
        } catch (RuntimeException e) {
            log.warn("job-queue falling back to in-memory: {}", e.getMessage());
            return new InMemoryJobQueue();
        }
    }

    /**
     * True when the tenant is known and is not ACTIVE. An unknown tenant is
     * treated as active so a registry hiccup cannot silently discard work.
     */
    private boolean tenantNotActive(String tenantId) {
        if (tenantRegistry == null) {
            return false;
        }
        try {
            return tenantRegistry.statusById(tenantId)
                    .map(status -> !"ACTIVE".equalsIgnoreCase(status))
                    .orElse(false);
        } catch (RuntimeException e) {
            log.warn("job-queue tenant check failed for {}: {}", tenantId, e.getMessage());
            return false;
        }
    }

    private static String newWorkerId() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "local";
        }
        return host + "-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
