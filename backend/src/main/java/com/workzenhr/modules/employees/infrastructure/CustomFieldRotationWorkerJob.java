package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.application.CustomFieldService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Daily-ops drain of async custom-field key-rotation jobs (V36, round 3):
 * fans out per active tenant and lets the employees service drain that
 * tenant's oldest PENDING job. Per-tenant failures are isolated (one
 * tenant's bad keys never stop the rest), mirroring the leave-accrual
 * worker. The actual key handling lives in the service (environment keys,
 * decrypt-all-first, terminal FAILED marks for pre-write refusals).
 */
@Component
public class CustomFieldRotationWorkerJob implements WorkerJobPort {

    private final CustomFieldService customFieldService;
    private final ObjectProvider<TenantDirectoryPort> tenantDirectory;

    public CustomFieldRotationWorkerJob(CustomFieldService customFieldService,
                                        ObjectProvider<TenantDirectoryPort> tenantDirectory) {
        this.customFieldService = customFieldService;
        this.tenantDirectory = tenantDirectory;
    }

    @Override
    public String jobName() {
        return "custom-fields-rotate";
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        TenantDirectoryPort directory = tenantDirectory == null ? null : tenantDirectory.getIfAvailable();
        if (directory == null) {
            return WorkerJobResult.ok(jobName(), "no tenant directory; skipped");
        }
        int drained = 0;
        int failedTenants = 0;
        for (String tenantId : directory.activeTenantIds(1000)) {
            try {
                customFieldService.runPendingRotationForTenant(tenantId);
                drained++;
            } catch (RuntimeException ex) {
                // Isolated: this tenant's job rolls back and stays PENDING;
                // the remaining tenants still drain.
                failedTenants++;
            }
        }
        return WorkerJobResult.ok(jobName(),
                "drained rotation jobs for " + drained + " tenant(s), " + failedTenants + " failure(s)");
    }
}
