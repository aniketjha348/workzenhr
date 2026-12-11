package com.workzenhr.modules.notifications.workflow.infrastructure;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.notifications.workflow.application.WorkflowEventDrainResult;
import com.workzenhr.modules.notifications.workflow.application.WorkflowEventQueueService;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.worker.application.JobQueuePort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import com.workzenhr.platform.worker.infrastructure.InMemoryJobQueue;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * V26: {@code fire()} is enqueue-only — the adapter delegates to the queue
 * service and never touches the rule engine on the producer thread.
 * Wave T4 adds the best-effort prompt drain: after the durable row, one
 * payload-free {@code workflow-evaluate} job is enqueued; its failure must
 * never reach the producer (the row still drains on the daily run).
 */
class WorkflowTriggerPortAdapterTest {

    private WorkflowEventQueueService queueService;
    private JobQueuePort jobQueue;
    private WorkflowTriggerPortAdapter adapter;

    @BeforeEach
    void setUp() {
        queueService = mock(WorkflowEventQueueService.class);
        jobQueue = mock(JobQueuePort.class);
        adapter = new WorkflowTriggerPortAdapter(queueService, providerOf(jobQueue));
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providerOf(T bean) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(bean);
        return provider;
    }

    @Test
    void fireEnqueuesWithExactArguments() {
        adapter.fire("tenant-1", "leave.decided", "{\"status\":\"APPROVED\"}");

        verify(queueService).enqueue("tenant-1", "leave.decided", "{\"status\":\"APPROVED\"}");
    }

    @Test
    void blankArgumentsAreNoOpsAndNeverReachTheQueue() {
        adapter.fire(null, "leave.decided", "{}");
        adapter.fire("tenant-1", " ", "{}");
        adapter.fire("tenant-1", "leave.decided", null);
        adapter.fire(" ", " ", " ");

        verify(queueService, never()).enqueue(anyString(), anyString(), anyString());
        verify(jobQueue, never()).enqueue(anyString(), anyString(), anyString());
    }

    @Test
    void enqueueFailuresAreSwallowedSoProducersNeverBreak() {
        doThrow(new IllegalStateException("repository exploded"))
                .when(queueService).enqueue(anyString(), anyString(), anyString());

        assertDoesNotThrow(() -> adapter.fire("tenant-1", "leave.decided", "{}"));
        // No durable row -> no prompt job either.
        verify(jobQueue, never()).enqueue(anyString(), anyString(), anyString());
    }

    // ------------------------------------------------------------ prompt drain

    @Test
    void fireAlsoEnqueuesPromptWorkflowEvaluateJobForTheTenant() {
        adapter.fire("tenant-1", "leave.decided", "{\"status\":\"APPROVED\"}");

        verify(queueService).enqueue("tenant-1", "leave.decided", "{\"status\":\"APPROVED\"}");
        verify(jobQueue).enqueue("workflow-evaluate", "leave.decided", "tenant-1");
    }

    @Test
    void promptEnqueueFailureIsIsolatedRowStillEnqueuedAndFireReturns() {
        doThrow(new IllegalStateException("redis down"))
                .when(jobQueue).enqueue(anyString(), anyString(), anyString());

        assertDoesNotThrow(() -> adapter.fire("tenant-1", "leave.decided", "{}"));

        // The durable queue row was still written first (fake queue service
        // captured it); the daily drain remains the guarantee.
        verify(queueService).enqueue("tenant-1", "leave.decided", "{}");
        verify(jobQueue).enqueue("workflow-evaluate", "leave.decided", "tenant-1");
    }

    @Test
    void absentJobQueueBeanSkipsPromptButKeepsRow() {
        @SuppressWarnings("unchecked")
        ObjectProvider<JobQueuePort> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);
        WorkflowTriggerPortAdapter noQueue = new WorkflowTriggerPortAdapter(queueService, emptyProvider);

        assertDoesNotThrow(() -> noQueue.fire("tenant-1", "leave.decided", "{}"));

        verify(queueService).enqueue("tenant-1", "leave.decided", "{}");
    }

    @Test
    void legacyCtorNeverPromptEnqueues() {
        WorkflowTriggerPortAdapter legacy = new WorkflowTriggerPortAdapter(queueService);

        assertDoesNotThrow(() -> legacy.fire("tenant-1", "leave.decided", "{}"));

        verify(queueService).enqueue("tenant-1", "leave.decided", "{}");
        verify(jobQueue, never()).enqueue(anyString(), anyString(), anyString());
    }

    /**
     * Drain-on-enqueue at service level: fire() -> captured job on a real
     * in-memory queue -> routed by job name (the same map JobQueueExecution
     * builds from WorkerJobPort beans) -> WorkflowEvaluateWorkerJob drains
     * the tenant. The prompt job itself carries no payload.
     */
    @Test
    void promptJobDrainsTenantThroughNamedHandler() {
        InMemoryJobQueue realQueue = new InMemoryJobQueue();
        JobQueuePort capturingQueue = new JobQueuePort() {
            @Override
            public JobEnvelope enqueue(String jobName, String trigger, String tenantId) {
                return realQueue.enqueue(jobName, trigger, tenantId);
            }

            @Override
            public JobEnvelope reserve(String workerId) {
                return realQueue.reserve(workerId);
            }

            @Override
            public void ack(String workerId, JobEnvelope job) {
                realQueue.ack(workerId, job);
            }

            @Override
            public boolean nack(String workerId, JobEnvelope job, int maxAttempts) {
                return realQueue.nack(workerId, job, maxAttempts);
            }

            @Override
            public Map<String, Long> depths() {
                return realQueue.depths();
            }

            @Override
            public List<JobEnvelope> deadLetters(int limit) {
                return realQueue.deadLetters(limit);
            }

            @Override
            public int recoverStalled(String workerId) {
                return realQueue.recoverStalled(workerId);
            }

            @Override
            public java.time.Duration stallTimeout() {
                return realQueue.stallTimeout();
            }
        };
        WorkflowTriggerPortAdapter prompting =
                new WorkflowTriggerPortAdapter(queueService, providerOf(capturingQueue));

        prompting.fire("tenant-1", "attendance.correction.decided", "{\"status\":\"APPROVED\"}");

        assertEquals(1L, realQueue.depths().get("pending"));
        JobQueuePort.JobEnvelope job = realQueue.reserve("test-worker");
        assertEquals("workflow-evaluate", job.jobName());
        assertEquals("tenant-1", job.tenantId());

        // Handler drains by tenant scan (the prompt job is payload-free).
        List<String> drainedTenants = new ArrayList<>();
        when(queueService.drainTenant(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(inv -> {
                    drainedTenants.add(inv.getArgument(0));
                    return new WorkflowEventDrainResult(1, 1, 0, 0);
                });
        TenantDirectoryPort tenantDirectory = mock(TenantDirectoryPort.class);
        when(tenantDirectory.activeTenantIds(org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of("tenant-1"));
        WorkflowEvaluateWorkerJob handler = new WorkflowEvaluateWorkerJob(queueService, tenantDirectory);

        // Same name routing JobQueueExecution performs over WorkerJobPort beans.
        Map<String, WorkerJobPort> handlersByName = Map.of(handler.jobName(), handler);
        WorkerJobPort routed = handlersByName.get(job.jobName());
        assertTrue(routed != null, "no handler registered for workflow-evaluate");
        WorkerJobResult result = routed.run(new WorkerJobContext("queue", Instant.now(), job.id()));

        assertTrue(result.success(), result.message());
        assertEquals(List.of("tenant-1"), drainedTenants);
        verify(queueService).drainTenant("tenant-1", WorkflowEvaluateWorkerJob.BATCH_PER_TENANT);
    }

    @Test
    void promptJobUsesRegisteredJobNameConstant() {
        adapter.fire("tenant-1", "offer.responded", "{}");

        ArgumentCaptor<String> jobName = ArgumentCaptor.forClass(String.class);
        verify(jobQueue).enqueue(jobName.capture(), anyString(), anyString());
        assertEquals(WorkflowEvaluateWorkerJob.JOB_NAME, jobName.getValue());
        assertEquals("workflow-evaluate", jobName.getValue());
    }
}
