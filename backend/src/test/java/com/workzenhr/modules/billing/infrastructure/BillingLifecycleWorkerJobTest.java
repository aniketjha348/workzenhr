package com.workzenhr.modules.billing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.application.BillingLifecycleService;
import com.workzenhr.modules.billing.application.BillingLifecycleSummary;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Billing lifecycle job: tenant fan-out with per-tenant failure isolation. */
class BillingLifecycleWorkerJobTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    @Test
    void fansOutPerTenantAndIsolatesFailures() {
        BillingLifecycleService service = mock(BillingLifecycleService.class);
        TenantDirectoryPort directory = mock(TenantDirectoryPort.class);
        when(directory.activeTenantIds(BillingLifecycleWorkerJob.MAX_TENANTS))
                .thenReturn(List.of("t1", "t2", "t3"));
        when(service.runForTenant("t1", NOW)).thenReturn(
                new BillingLifecycleSummary(1, 0, 0, 0, 0, 1, 0, 0));
        when(service.runForTenant("t2", NOW)).thenThrow(new IllegalStateException("boom"));
        when(service.runForTenant("t3", NOW)).thenReturn(
                new BillingLifecycleSummary(1, 1, 0, 1, 0, 0, 0, 0));
        BillingLifecycleWorkerJob job = new BillingLifecycleWorkerJob(
                service, directory, Clock.fixed(NOW, ZoneOffset.UTC));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message())
                .contains("scanned 2 tenant(s)")
                .contains("1 trial expiry")
                .contains("1 downgrade")
                .contains("1 reminder(s)")
                .contains("1 tenant(s) failed");
        verify(service).runForTenant("t3", NOW);
    }

    @Test
    void noTenantsIsAnHonestNoOp() {
        BillingLifecycleService service = mock(BillingLifecycleService.class);
        TenantDirectoryPort directory = mock(TenantDirectoryPort.class);
        when(directory.activeTenantIds(BillingLifecycleWorkerJob.MAX_TENANTS))
                .thenReturn(List.of());
        BillingLifecycleWorkerJob job = new BillingLifecycleWorkerJob(
                service, directory, Clock.fixed(NOW, ZoneOffset.UTC));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("no live tenants");
    }
}
