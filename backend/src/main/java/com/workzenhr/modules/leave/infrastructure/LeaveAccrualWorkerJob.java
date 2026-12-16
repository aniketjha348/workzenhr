package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveAccrualService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Daily-ops leave-accrual posting — port of
 * {@code daily-ops-leave-accrual.server.ts} at the module boundary.
 *
 * <p>The TS job enumerated every non-EXITED employee of every tenant. In the
 * modular-monolith Java port the population and the leave-year policy are
 * resolved by {@link LeaveAccrualService#postLeaveAccruals(String, String)}
 * (documented there: balance holders for the year, CALENDAR policy), so this
 * job is the missing trigger: it enumerates live tenants through the
 * foundation {@link TenantDirectoryPort} and posts one tenant at a time.
 *
 * <p>Isolation: each tenant is posted in its own transaction (the service
 * method is transactional), and a failing tenant is recorded and skipped —
 * one broken workspace cannot stop the rest of the batch. The dedupe stamp in
 * the leave ledger ({@code ACCRUAL:YYYY-MM}) makes re-runs idempotent, so a
 * manual re-run after fixing data is always safe.
 */
@Component
public class LeaveAccrualWorkerJob implements WorkerJobPort {

    /** Job name shown in the daily-ops summary. */
    public static final String JOB_NAME = "leave-accrual";

    /** Bound on tenants per run; the scheduler runs daily, so this is generous. */
    static final int MAX_TENANTS = 10_000;

    private static final Logger log = LoggerFactory.getLogger(LeaveAccrualWorkerJob.class);

    private final LeaveAccrualService leaveAccrualService;
    private final TenantDirectoryPort tenantDirectoryPort;
    private final Clock clock;

    public LeaveAccrualWorkerJob(LeaveAccrualService leaveAccrualService,
                                 TenantDirectoryPort tenantDirectoryPort,
                                 Clock clock) {
        this.leaveAccrualService = leaveAccrualService;
        this.tenantDirectoryPort = tenantDirectoryPort;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        if (tenantDirectoryPort == null || leaveAccrualService == null) {
            return WorkerJobResult.ok(JOB_NAME, "no tenant directory/accrual service available");
        }
        String today = LocalDate.now(clock).toString();
        java.util.List<String> tenants = tenantDirectoryPort.activeTenantIds(MAX_TENANTS);
        if (tenants == null || tenants.isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no live tenants");
        }
        int posted = 0;
        int expired = 0;
        int failed = 0;
        for (String tenantId : tenants) {
            if (tenantId == null || tenantId.isBlank()) {
                continue;
            }
            try {
                posted += leaveAccrualService.postLeaveAccruals(tenantId, today);
                // V16: aged carry-forward expiry (idempotent EXPIRED ledger writes).
                expired += leaveAccrualService.expireCarryForward(tenantId, today);
            } catch (RuntimeException ex) {
                failed++;
                log.warn("leave-accrual failed for tenant {} on {}", tenantId, today, ex);
            }
        }
        String message = "posted " + posted + " accrual credit(s), expired " + expired
                + " carry-forward(s) across "
                + (tenants.size() - failed) + " tenant(s)";
        if (failed > 0) {
            message += "; " + failed + " tenant(s) failed (see log)";
        }
        log.info("leave-accrual {}: {}", today, message);
        return WorkerJobResult.ok(JOB_NAME, message, Instant.now());
    }
}
