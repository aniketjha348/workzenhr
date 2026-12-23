package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.application.BillingLifecycleService;
import com.workzenhr.modules.billing.application.BillingLifecycleSummary;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Daily-ops trigger for the billing lifecycle. Follows the
 * {@code LeaveAccrualWorkerJob} fan-out shape: enumerate live tenants through
 * the foundation {@link TenantDirectoryPort}, run one idempotent pass per
 * tenant, isolate per-tenant failures.
 *
 * <p>Declaring this bean is the whole registration: {@code DailyOpsJob}
 * invokes every {@code WorkerJobPort} bean on the scheduled run.
 */
@Component
public class BillingLifecycleWorkerJob implements WorkerJobPort {

    /** Job name shown in the daily-ops summary / queued by name. */
    public static final String JOB_NAME = "billing-lifecycle";

    /** Bound on tenants per run; the scheduler runs daily, so this is generous. */
    static final int MAX_TENANTS = 10_000;

    private static final Logger log = LoggerFactory.getLogger(BillingLifecycleWorkerJob.class);

    private final BillingLifecycleService billingLifecycleService;
    private final TenantDirectoryPort tenantDirectoryPort;
    private final Clock clock;

    public BillingLifecycleWorkerJob(BillingLifecycleService billingLifecycleService,
                                     TenantDirectoryPort tenantDirectoryPort,
                                     Clock clock) {
        this.billingLifecycleService = billingLifecycleService;
        this.tenantDirectoryPort = tenantDirectoryPort;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        if (billingLifecycleService == null || tenantDirectoryPort == null) {
            return WorkerJobResult.ok(JOB_NAME,
                    "no billing lifecycle service/tenant directory available");
        }
        List<String> tenants = tenantDirectoryPort.activeTenantIds(MAX_TENANTS);
        if (tenants == null || tenants.isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no live tenants");
        }
        // Only ACTIVE workspaces: suspended tenants get no reminder mail and
        // no background plan changes (they regain maintenance on reactivation).
        List<com.workzenhr.platform.tenant.TenantDirectoryEntry> entries =
                tenantDirectoryPort.findByIds(tenants);
        java.util.Set<String> activeIds = new java.util.HashSet<>();
        if (entries != null) {
            for (com.workzenhr.platform.tenant.TenantDirectoryEntry entry : entries) {
                if (entry != null && entry.id() != null && "ACTIVE".equalsIgnoreCase(entry.status())) {
                    activeIds.add(entry.id());
                }
            }
        }
        tenants = tenants.stream().filter(activeIds::contains).toList();
        if (tenants.isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no active tenants");
        }
        Instant now = Instant.now(clock);
        BillingLifecycleSummary total = BillingLifecycleSummary.empty();
        int failed = 0;
        for (String tenantId : tenants) {
            if (tenantId == null || tenantId.isBlank()) {
                continue;
            }
            try {
                BillingLifecycleSummary summary =
                        billingLifecycleService.runForTenant(tenantId, now);
                total = total.plus(summary);
            } catch (RuntimeException ex) {
                failed++;
                log.warn("billing-lifecycle failed for tenant {}", tenantId, ex);
            }
        }
        String message = "scanned " + total.scanned() + " tenant(s), "
                + total.trialsExpired() + " trial expiry, "
                + total.pastDue() + " past due, "
                + total.downgraded() + " downgrade, "
                + total.scheduledApplied() + " scheduled change, "
                + total.remindersSent() + " reminder(s)";
        if (total.remindersSkipped() > 0) {
            message += ", " + total.remindersSkipped() + " reminder(s) deferred";
        }
        if (failed > 0) {
            message += "; " + failed + " tenant(s) failed (see log)";
        }
        log.info("billing-lifecycle: {}", message);
        return WorkerJobResult.ok(JOB_NAME, message, Instant.now(clock));
    }
}
