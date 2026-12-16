package com.workzenhr.platform.worker.application;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkerJobContextTest {

    @Test
    void storesTrimmedFields() {
        Instant startedAt = Instant.parse("2026-12-09T02:00:00Z");

        WorkerJobContext ctx = new WorkerJobContext(" scheduled ", startedAt, " corr-1 ");

        assertEquals("scheduled", ctx.trigger());
        assertEquals(startedAt, ctx.startedAt());
        assertEquals("corr-1", ctx.correlationId());
    }

    @Test
    void rejectsBlankTriggerOrCorrelationId() {
        Instant now = Instant.now();

        assertThrows(IllegalArgumentException.class,
                () -> new WorkerJobContext(" ", now, "corr-1"));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkerJobContext(null, now, "corr-1"));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkerJobContext("scheduled", now, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkerJobContext("scheduled", now, null));
    }

    @Test
    void rejectsNullStartedAt() {
        assertThrows(NullPointerException.class,
                () -> new WorkerJobContext("scheduled", null, "corr-1"));
    }

    @Test
    void scheduledFactoryGeneratesTriggerAndUniqueCorrelationIds() {
        Instant now = Instant.now();

        WorkerJobContext first = WorkerJobContext.scheduled(now);
        WorkerJobContext second = WorkerJobContext.scheduled(now);

        assertEquals("scheduled", first.trigger());
        assertEquals(now, first.startedAt());
        assertNotNull(first.correlationId());
        assertTrue(!first.correlationId().isBlank());
        assertNotEquals(first.correlationId(), second.correlationId());
    }
}
