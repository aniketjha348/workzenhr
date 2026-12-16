package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveAccrualService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LeaveAccrualWorkerJobTest {

    private LeaveAccrualService accrualService;
    private TenantDirectoryPort tenantDirectoryPort;
    private LeaveAccrualWorkerJob job;

    @BeforeEach
    void setUp() {
        accrualService = mock(LeaveAccrualService.class);
        tenantDirectoryPort = mock(TenantDirectoryPort.class);
        job = new LeaveAccrualWorkerJob(accrualService, tenantDirectoryPort,
                Clock.fixed(Instant.parse("2026-07-01T02:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void postsAccrualsForEveryLiveTenantWithTodaysDate() {
        when(tenantDirectoryPort.activeTenantIds(LeaveAccrualWorkerJob.MAX_TENANTS))
                .thenReturn(List.of("t-1", "t-2"));
        when(accrualService.postLeaveAccruals("t-1", "2026-07-01")).thenReturn(3);
        when(accrualService.postLeaveAccruals("t-2", "2026-07-01")).thenReturn(2);

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertTrue(result.message().contains("posted 5"));
        assertTrue(result.message().contains("2 tenant(s)"));
        verify(accrualService).postLeaveAccruals("t-1", "2026-07-01");
        verify(accrualService).postLeaveAccruals("t-2", "2026-07-01");
    }

    @Test
    void oneFailingTenantDoesNotStopTheOthers() {
        when(tenantDirectoryPort.activeTenantIds(LeaveAccrualWorkerJob.MAX_TENANTS))
                .thenReturn(List.of("t-bad", "t-good"));
        when(accrualService.postLeaveAccruals(eq("t-bad"), anyString()))
                .thenThrow(new IllegalStateException("broken data"));
        when(accrualService.postLeaveAccruals("t-good", "2026-07-01")).thenReturn(4);

        WorkerJobResult result = job.run(null);

        assertTrue(result.success());
        assertTrue(result.message().contains("1 tenant(s) failed"));
        verify(accrualService).postLeaveAccruals("t-good", "2026-07-01");
    }

    @Test
    void noLiveTenantsIsAnHonestNoOp() {
        when(tenantDirectoryPort.activeTenantIds(LeaveAccrualWorkerJob.MAX_TENANTS))
                .thenReturn(List.of());

        WorkerJobResult result = job.run(null);

        assertTrue(result.success());
        assertEquals("no live tenants", result.message());
        verifyNoInteractions(accrualService);
    }

    @Test
    void blankTenantIdsAreSkipped() {
        when(tenantDirectoryPort.activeTenantIds(LeaveAccrualWorkerJob.MAX_TENANTS))
                .thenReturn(java.util.Arrays.asList(null, " ", "t-1"));
        when(accrualService.postLeaveAccruals("t-1", "2026-07-01")).thenReturn(1);

        job.run(null);

        verify(accrualService).postLeaveAccruals("t-1", "2026-07-01");
        verify(accrualService, org.mockito.Mockito.times(1))
                .postLeaveAccruals(anyString(), anyString());
    }
}
