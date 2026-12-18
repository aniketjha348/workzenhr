package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Frequent trigger for pending webhook deliveries (OPS-01), instead of relying
 * on the daily-ops batch (~24h worst-case latency). Runs the same idempotent
 * {@link WebhookDeliveryWorkerJob} as daily-ops: per-tenant fan-out, bounded
 * batch per tenant, and a committed per-row claim before every HTTP call, so
 * overlapping firings on this node or runs on other replicas never
 * double-deliver a row.
 *
 * <p>Cadence is configuration: {@code workzenhr.webhook.delivery.cron}
 * (default every minute) and {@code ...scheduler-enabled} (default true;
 * disable to fall back to daily-ops only, e.g. in tests). The overlap guard is
 * per JVM; cross-node safety comes from the outbox claim, not this guard.
 * Failures are logged and swallowed so the scheduling thread survives.
 */
@Component
@ConditionalOnProperty(name = "workzenhr.webhook.delivery.scheduler-enabled",
        havingValue = "true", matchIfMissing = true)
public class WebhookDeliveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryScheduler.class);

    private final WebhookDeliveryWorkerJob workerJob;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<WorkerJobResult> lastRun = new AtomicReference<>();

    public WebhookDeliveryScheduler(WebhookDeliveryWorkerJob workerJob) {
        this.workerJob = workerJob;
    }

    /** Cron-driven delivery pass; at most one runs at a time on this node. */
    @Scheduled(cron = "${workzenhr.webhook.delivery.cron:0 * * * * *}")
    public void runDeliveryPass() {
        if (!running.compareAndSet(false, true)) {
            log.debug("webhook delivery pass skipped: previous pass still running");
            return;
        }
        try {
            WorkerJobResult result = workerJob.run(WorkerJobContext.scheduled(Instant.now()));
            lastRun.set(result);
            if (result != null && !result.success()) {
                log.warn("webhook delivery pass reported failure: {}", result.message());
            }
        } catch (RuntimeException ex) {
            // Never kill the scheduling thread; the next firing retries.
            log.warn("webhook delivery pass failed: {}", ex.getMessage(), ex);
        } finally {
            running.set(false);
        }
    }

    /** Result of the most recent pass, if one has finished on this node. */
    public Optional<WorkerJobResult> getLastRun() {
        return Optional.ofNullable(lastRun.get());
    }
}
