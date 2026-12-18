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
 * <p>Cadence: the {@code WebhookDeliveryScheduler} runs this handler every
 * minute by default (configurable), and daily-ops/queue-by-name remain
 * additional triggers. Per-row claims make those overlapping triggers safe.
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
        // Alert signal for operators: repeated receiver failures or a broken
        // tenant pass must be visible in logs even though the aggregate job
        // result stays successful (one receiver must not fail the batch).
        if (failed > 0 || retryScheduled > 0 || failedTenants > 0) {
            log.warn("webhook-delivery {} (correlationId={})", message,
                    ctx == null ? null : ctx.correlationId());
        } else {
            log.info("webhook-delivery {} (correlationId={})", message,
                    ctx == null ? null : ctx.correlationId());
        }
        return WorkerJobResult.ok(JOB_NAME, message, Instant.now());
    }
}
