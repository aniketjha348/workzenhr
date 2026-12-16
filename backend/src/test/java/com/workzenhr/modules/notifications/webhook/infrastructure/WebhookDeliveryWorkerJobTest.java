package com.workzenhr.modules.notifications.webhook.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.notifications.webhook.application.WebhookDeliverResult;
import com.workzenhr.modules.notifications.webhook.application.WebhookService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebhookDeliveryWorkerJobTest {

    private WebhookService webhookService;
    private TenantDirectoryPort tenantDirectoryPort;
    private WebhookDeliveryWorkerJob job;

    @BeforeEach
    void setUp() {
        webhookService = mock(WebhookService.class);
        tenantDirectoryPort = mock(TenantDirectoryPort.class);
        job = new WebhookDeliveryWorkerJob(webhookService, tenantDirectoryPort);
    }

    @Test
    void jobNameIsStable() {
        assertEquals("webhook-delivery", job.jobName());
    }

    @Test
    void fansOutPerTenantAndAggregatesCounts() {
        when(tenantDirectoryPort.activeTenantIds(anyInt())).thenReturn(List.of("tenant-1", "tenant-2"));
        when(webhookService.deliverPending(eq("tenant-1"), anyInt()))
                .thenReturn(new WebhookDeliverResult(2, 1, 1, 0));
        when(webhookService.deliverPending(eq("tenant-2"), anyInt()))
                .thenReturn(new WebhookDeliverResult(1, 0, 0, 1));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertTrue(result.message().contains("attempted 3"));
        assertTrue(result.message().contains("succeeded 1"));
        assertTrue(result.message().contains("failed 1"));
        verify(webhookService).deliverPending(eq("tenant-1"), eq(WebhookDeliveryWorkerJob.BATCH_PER_TENANT));
        verify(webhookService).deliverPending(eq("tenant-2"), eq(WebhookDeliveryWorkerJob.BATCH_PER_TENANT));
    }

    @Test
    void oneTenantsFailureDoesNotStopTheBatch() {
        when(tenantDirectoryPort.activeTenantIds(anyInt())).thenReturn(List.of("tenant-1", "tenant-2"));
        when(webhookService.deliverPending(eq("tenant-1"), anyInt()))
                .thenThrow(new IllegalStateException("db down"));
        when(webhookService.deliverPending(eq("tenant-2"), anyInt()))
                .thenReturn(new WebhookDeliverResult(1, 1, 0, 0));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertTrue(result.message().contains("1 tenant(s) failed"));
        verify(webhookService).deliverPending(eq("tenant-2"), anyInt());
    }

    @Test
    void noLiveTenantsIsHonestNoOp() {
        when(tenantDirectoryPort.activeTenantIds(anyInt())).thenReturn(List.of());

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertEquals("no live tenants", result.message());
    }
}
