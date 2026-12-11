package com.workzenhr.modules.notifications.webhook.infrastructure;

import com.workzenhr.modules.notifications.webhook.application.WebhookDeliverResult;
import com.workzenhr.modules.notifications.webhook.application.WebhookService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Daily-ops trigger for pending webhook deliveries (declared bean =
 * registered: {@code DailyOpsJob} invokes every {@code WorkerJobPort} bean,
 * and the queue consumer can also run this handler by job name). Follows the
 * {@code LeaveAccrualWorkerJob} fan-out shape: enumerate live tenants through
 * the foundation {@link TenantDirectoryPort}, run one bounded delivery pass
 * per tenant, isolate per-tenant failures.
 *
 * <p>Individual delivery failures are recorded on their outbox rows (retry /
 * terminal FAILED), not as job failures — one bad receiver must not fail the
 * whole daily batch. The job reports aggregate counts.
 *
 * <p>Known cadence limit, honestly: the daily-ops cron is the current
 * trigger, so worst-case delivery latency is ~24h until a shorter poll is
 * configured. {@code enqueue} callers may also invoke
 * {@link WebhookService#deliverPending} directly when latency matters.
 */
@Component
public class WebhookDeliveryWorkerJob implements WorkerJobPort {

    /** Job name shown in the daily-ops summary / queued by name. */
    public static final String JOB_NAME = "webhook-delivery";

    /** Bound on tenants per run; the scheduler runs daily, so this is generous. */
    static final int MAX_TENANTS = 10_000;

    /** Bounded deliveries per tenant per pass (service also caps at its own max). */
    static final int BATCH_PER_TENANT = 50;

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryWorkerJob.class);

    private final WebhookService webhookService;
    private final TenantDirectoryPort tenantDirectoryPort;

    public WebhookDeliveryWorkerJob(WebhookService webhookService,
                                    TenantDirectoryPort tenantDirectoryPort) {
        this.webhookService = webhookService;
        this.tenantDirectoryPort = tenantDirectoryPort;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        if (webhookService == null || tenantDirectoryPort == null) {
            return WorkerJobResult.ok(JOB_NAME, "no webhook service/tenant directory available");
        }
        List<String> tenants = tenantDirectoryPort.activeTenantIds(MAX_TENANTS);
        if (tenants == null || tenants.isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no live tenants");
        }
        int attempted = 0;
        int succeeded = 0;
        int retryScheduled = 0;
        int failed = 0;
        int failedTenants = 0;
        for (String tenantId : tenants) {
            if (tenantId == null || tenantId.isBlank()) {
                continue;
            }
            try {
                WebhookDeliverResult result = webhookService.deliverPending(tenantId, BATCH_PER_TENANT);
                if (result != null) {
                    attempted += result.attempted();
                    succeeded += result.succeeded();
                    retryScheduled += result.retryScheduled();
                    failed += result.failed();
                }
            } catch (RuntimeException ex) {
                failedTenants++;
                log.warn("webhook-delivery failed for tenant {} (correlationId={})",
                        tenantId, ctx == null ? null : ctx.correlationId(), ex);
            }
        }
        String message = "attempted " + attempted + ", succeeded " + succeeded
                + ", retry scheduled " + retryScheduled + ", failed " + failed
                + " across " + tenants.size() + " tenant(s)";
        if (failedTenants > 0) {
            message += "; " + failedTenants + " tenant(s) failed (see log)";
        }
        log.info("webhook-delivery {} (correlationId={})", message,
                ctx == null ? null : ctx.correlationId());
        return WorkerJobResult.ok(JOB_NAME, message, Instant.now());
    }
}
