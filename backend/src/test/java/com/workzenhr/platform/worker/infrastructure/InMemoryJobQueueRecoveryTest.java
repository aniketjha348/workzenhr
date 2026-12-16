package com.workzenhr.platform.worker.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.workzenhr.platform.worker.application.JobQueuePort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Awaiting worker ids are random per process, so recovery must find claims by age, not id. */
class InMemoryJobQueueRecoveryTest {

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));

        void advance(Duration by) {
            now.updateAndGet(t -> t.plus(by));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @Test
    void abandonedJobFromAnotherWorkerIsRequeuedAfterStallTimeout() {
        MutableClock clock = new MutableClock();
        InMemoryJobQueue queue = new InMemoryJobQueue(Duration.ofMinutes(15), clock);

        JobQueuePort.JobEnvelope job = queue.enqueue("leave-accrual", "manual", "tenant-1");
        JobQueuePort.JobEnvelope claimed = queue.reserve("dead-worker-id");
        assertNotNull(claimed);
        assertEquals(0L, queue.depths().get("pending"));

        clock.advance(Duration.ofMinutes(10));
        assertEquals(0, queue.recoverAbandoned(), "not stalled yet");
        assertNull(queue.reserve("other-worker"));

        clock.advance(Duration.ofMinutes(6));
        assertEquals(1, queue.recoverAbandoned(), "old worker's claim is now expired");
        assertEquals(1L, queue.depths().get("pending"));
        assertEquals(0L, queue.depths().get("processing"));

        JobQueuePort.JobEnvelope reassigned = queue.reserve("new-worker");
        assertNotNull(reassigned);
        assertEquals(job.id(), reassigned.id());
        queue.ack("new-worker", reassigned);
        assertEquals(0L, queue.depths().get("pending"));
    }
}
