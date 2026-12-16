package com.workzenhr.modules.notifications.workflow.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.notifications.workflow.application.WorkflowEventDrainResult;
import com.workzenhr.modules.notifications.workflow.application.WorkflowEventQueueService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorkflowEvaluateWorkerJobTest {

    private WorkflowEventQueueService queueService;
    private TenantDirectoryPort tenantDirectory;
    private WorkflowEvaluateWorkerJob job;

    @BeforeEach
    void setUp() {
        queueService = mock(WorkflowEventQueueService.class);
        tenantDirectory = mock(TenantDirectoryPort.class);
        job = new WorkflowEvaluateWorkerJob(queueService, tenantDirectory);
    }

    private static WorkerJobContext ctx() {
        return new WorkerJobContext("scheduled", Instant.now(), "corr-1");
    }

    @Test
    void jobNameIsWorkflowEvaluate() {
        assertEquals("workflow-evaluate", job.jobName());
        assertEquals("workflow-evaluate", WorkflowEvaluateWorkerJob.JOB_NAME);
    }

    @Test
    void runFansOutPerActiveTenantAndAggregatesCounts() {
        when(tenantDirectory.activeTenantIds(anyInt())).thenReturn(List.of("tenant-1", "tenant-2"));
        when(queueService.drainTenant("tenant-1", WorkflowEvaluateWorkerJob.BATCH_PER_TENANT))
                .thenReturn(new WorkflowEventDrainResult(3, 2, 1, 0));
        when(queueService.drainTenant("tenant-2", WorkflowEvaluateWorkerJob.BATCH_PER_TENANT))
                .thenReturn(new WorkflowEventDrainResult(1, 0, 0, 1));

        WorkerJobResult result = job.run(ctx());

        assertTrue(result.success(), result.message());
        assertEquals("workflow-evaluate", result.jobName());
        assertTrue(result.message().contains("attempted 4"), result.message());
        assertTrue(result.message().contains("done 2"), result.message());
        assertTrue(result.message().contains("retry scheduled 1"), result.message());
        assertTrue(result.message().contains("failed 1"), result.message());
        verify(queueService).drainTenant(eq("tenant-1"), anyInt());
        verify(queueService).drainTenant(eq("tenant-2"), anyInt());
    }

    @Test
    void runWithNoLiveTenantsIsAnOkNoOp() {
        when(tenantDirectory.activeTenantIds(anyInt())).thenReturn(List.of());

        WorkerJobResult result = job.run(ctx());

        assertTrue(result.success());
        assertEquals("no live tenants", result.message());
        verify(queueService, never()).drainTenant(anyString(), anyInt());
    }

    @Test
    void oneTenantThrowingIsIsolatedAndOtherTenantsStillDrain() {
        when(tenantDirectory.activeTenantIds(anyInt())).thenReturn(List.of("tenant-1", "tenant-2"));
        when(queueService.drainTenant(eq("tenant-1"), anyInt()))
                .thenThrow(new IllegalStateException("batch exploded"));
        when(queueService.drainTenant(eq("tenant-2"), anyInt()))
                .thenReturn(new WorkflowEventDrainResult(1, 1, 0, 0));

        WorkerJobResult result = job.run(ctx());

        assertTrue(result.success(), result.message());
        assertTrue(result.message().contains("done 1"), result.message());
        assertTrue(result.message().contains("1 tenant(s) failed"), result.message());
    }

    @Test
    void runWithoutDependenciesIsAnOkNoOp() {
        WorkflowEvaluateWorkerJob bare = new WorkflowEvaluateWorkerJob(null, null);

        WorkerJobResult result = bare.run(ctx());

        assertTrue(result.success());
        assertTrue(result.message().contains("no workflow queue service"), result.message());
    }
}
