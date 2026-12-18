package com.workzenhr.modules.notifications.webhook.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WebhookDeliverySchedulerTest {

    private final WebhookDeliveryWorkerJob workerJob = mock(WebhookDeliveryWorkerJob.class);
    private final WebhookDeliveryScheduler scheduler = new WebhookDeliveryScheduler(workerJob);

    @Test
    void runsTheWorkerJobWithAScheduledContextAndStoresTheResult() {
        WorkerJobResult expected = WorkerJobResult.ok("webhook-delivery", "attempted 1");
        when(workerJob.run(any(WorkerJobContext.class))).thenReturn(expected);

        scheduler.runDeliveryPass();

        ArgumentCaptor<WorkerJobContext> captor = ArgumentCaptor.forClass(WorkerJobContext.class);
        verify(workerJob).run(captor.capture());
        assertEquals("scheduled", captor.getValue().trigger());
        assertEquals(expected, scheduler.getLastRun().orElseThrow());
    }

    @Test
    void overlappingFiringIsSkippedByThePerNodeGuard() {
        AtomicReference<WebhookDeliveryScheduler> ref = new AtomicReference<>();
        when(workerJob.run(any(WorkerJobContext.class))).thenAnswer(invocation -> {
            // Re-entrant firing while the first pass is still running.
            ref.get().runDeliveryPass();
            return WorkerJobResult.ok("webhook-delivery", "attempted 0");
        });
        ref.set(scheduler);

        scheduler.runDeliveryPass();

        verify(workerJob, times(1)).run(any(WorkerJobContext.class));
    }

    @Test
    void workerFailureIsSwallowedSoTheSchedulingThreadSurvives() {
        when(workerJob.run(any(WorkerJobContext.class)))
                .thenThrow(new IllegalStateException("db down"));

        scheduler.runDeliveryPass();

        assertTrue(scheduler.getLastRun().isEmpty());
        // A following firing still runs the job.
        when(workerJob.run(any(WorkerJobContext.class)))
                .thenReturn(WorkerJobResult.ok("webhook-delivery", "attempted 0"));
        scheduler.runDeliveryPass();
        assertTrue(scheduler.getLastRun().isPresent());
    }
}
