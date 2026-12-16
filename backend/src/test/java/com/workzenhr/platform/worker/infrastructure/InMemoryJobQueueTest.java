package com.workzenhr.platform.worker.infrastructure;

import com.workzenhr.platform.worker.application.JobQueuePort.JobEnvelope;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryJobQueueTest {

    private final InMemoryJobQueue queue = new InMemoryJobQueue();

    @Test
    void enqueueThenReserveClaimedExactlyOnce() {
        JobEnvelope job = queue.enqueue("leave-accrual", "manual", "tenant-1");

        JobEnvelope claimed = queue.reserve("w1");

        assertNotNull(claimed);
        assertEquals(job.id(), claimed.id());
        assertEquals("leave-accrual", claimed.jobName());
        assertEquals("manual", claimed.trigger());
        assertNull(queue.reserve("w2"), "a claimed job is invisible to other workers");
    }

    @Test
    void jobsAreFifoAndEnqueueRejectsBlankName() {
        JobEnvelope first = queue.enqueue("a", "t", "tenant-1");
        JobEnvelope second = queue.enqueue("b", "t", "tenant-1");

        assertEquals(first.id(), queue.reserve("w1").id());
        assertEquals(second.id(), queue.reserve("w1").id());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> queue.enqueue("  ", "t", "tenant-1"));
    }

    @Test
    void ackRemovesJobFromProcessing() {
        JobEnvelope job = queue.enqueue("a", "t", "tenant-1");
        queue.reserve("w1");

        queue.ack("w1", job);

        assertEquals(0L, queue.depths().get("processing"));
        assertEquals(0L, queue.depths().get("pending"));
    }

    @Test
    void nackRequeuesUntilMaxAttemptsThenDeadLetters() {
        JobEnvelope job = queue.enqueue("flaky", "t", "tenant-1");
        JobEnvelope first = queue.reserve("w1");

        assertTrue(queue.nack("w1", first, 3));
        JobEnvelope second = queue.reserve("w1");
        assertEquals(1, second.attempts());

        assertTrue(queue.nack("w1", second, 3));
        JobEnvelope third = queue.reserve("w1");
        assertEquals(2, third.attempts());

        assertFalse(queue.nack("w1", third, 3), "third attempt exhausts maxAttempts=3");
        assertEquals(1L, queue.depths().get("dead"));
        assertEquals("flaky", queue.deadLetters(10).get(0).jobName());
        assertNull(queue.reserve("w1"), "dead-lettered job is not retried");
    }

    @Test
    void recoverStalledReturnsStrandedJobsToPending() {
        queue.enqueue("a", "t", "tenant-1");
        queue.enqueue("b", "t", "tenant-1");
        queue.reserve("crashed-worker");
        queue.reserve("crashed-worker");

        int recovered = queue.recoverStalled("crashed-worker");

        assertEquals(2, recovered);
        assertEquals(2L, queue.depths().get("pending"));
        assertEquals(0L, queue.depths().get("processing"));
        assertEquals("a", queue.reserve("fresh-worker").jobName(), "FIFO order preserved after recovery");
    }

    @Test
    void reserveReturnsNullWhenEmpty() {
        assertNull(queue.reserve("w1"));
        assertEquals(0L, queue.depths().get("pending"));
    }
}
