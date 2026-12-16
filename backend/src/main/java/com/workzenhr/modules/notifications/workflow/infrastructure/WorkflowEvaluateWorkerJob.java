package com.workzenhr.modules.notifications.workflow.infrastructure;

import com.workzenhr.modules.notifications.workflow.application.WorkflowEventDrainResult;
import com.workzenhr.modules.notifications.workflow.application.WorkflowEventQueueService;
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
 * Daily-ops trigger for async workflow evaluation (declared bean =
 * registered: {@code DailyOpsJob} invokes every {@code WorkerJobPort} bean,
 * and the queue consumer can also run this handler by job name). Mirrors
 * {@link com.workzenhr.modules.notifications.webhook.infrastructure.WebhookDeliveryWorkerJob}:
 * enumerate live tenants through the foundation {@link TenantDirectoryPort},
 * run one bounded drain pass per tenant, isolate per-tenant failures.
 *
 * <p>Individual row failures are recorded on their queue rows (retry /
 * terminal FAILED), not as job failures — one poison event must not fail the
 * whole daily batch. The job reports aggregate counts.
 *
 * <p>Known cadence limit, honestly: the daily-ops cron is the current
 * trigger, so worst-case evaluation latency is ~24h until a shorter poll is
 * configured. The durable queue row is what makes that latency safe (no
 * event is lost across restarts); code that needs rule effects sooner may
 * call {@link WorkflowEventQueueService#drainTenant} directly.
 */
@Component
public class WorkflowEvaluateWorkerJob implements WorkerJobPort {

    /** Job name shown in the daily-ops summary / queued by name. */
    public static final String JOB_NAME = "workflow-evaluate";

    /** Bound on tenants per run; the scheduler runs daily, so this is generous. */
    static final int MAX_TENANTS = 10_000;

    /** Bounded queue rows per tenant per pass (service also caps at its own max). */
    static final int BATCH_PER_TENANT = 50;

    private static final Logger log = LoggerFactory.getLogger(WorkflowEvaluateWorkerJob.class);

    private final WorkflowEventQueueService workflowEventQueueService;
    private final TenantDirectoryPort tenantDirectoryPort;

    public WorkflowEvaluateWorkerJob(WorkflowEventQueueService workflowEventQueueService,
                                     TenantDirectoryPort tenantDirectoryPort) {
        this.workflowEventQueueService = workflowEventQueueService;
        this.tenantDirectoryPort = tenantDirectoryPort;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        if (workflowEventQueueService == null || tenantDirectoryPort == null) {
            return WorkerJobResult.ok(JOB_NAME, "no workflow queue service/tenant directory available");
        }
        List<String> tenants = tenantDirectoryPort.activeTenantIds(MAX_TENANTS);
        if (tenants == null || tenants.isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no live tenants");
        }
        int attempted = 0;
        int done = 0;
        int retried = 0;
        int failed = 0;
        int failedTenants = 0;
        for (String tenantId : tenants) {
            if (tenantId == null || tenantId.isBlank()) {
                continue;
            }
            try {
                WorkflowEventDrainResult result =
                        workflowEventQueueService.drainTenant(tenantId, BATCH_PER_TENANT);
                if (result != null) {
                    attempted += result.attempted();
                    done += result.done();
                    retried += result.retried();
                    failed += result.failed();
                }
            } catch (RuntimeException ex) {
                failedTenants++;
                log.warn("workflow-evaluate failed for tenant {} (correlationId={})",
                        tenantId, ctx == null ? null : ctx.correlationId(), ex);
            }
        }
        String message = "attempted " + attempted + ", done " + done
                + ", retry scheduled " + retried + ", failed " + failed
                + " across " + tenants.size() + " tenant(s)";
        if (failedTenants > 0) {
            message += "; " + failedTenants + " tenant(s) failed (see log)";
        }
        log.info("workflow-evaluate {} (correlationId={})", message,
                ctx == null ? null : ctx.correlationId());
        return WorkerJobResult.ok(JOB_NAME, message, Instant.now());
    }
}
