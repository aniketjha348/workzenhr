package com.workzenhr.platform.worker.application;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkerJobResultTest {

    @Test
    void okFactoryPreservesFields() {
        Instant finishedAt = Instant.parse("2026-12-09T02:00:00Z");

        WorkerJobResult result = WorkerJobResult.ok("leave-accrual", "posted 3", finishedAt);

        assertEquals("leave-accrual", result.jobName());
        assertTrue(result.success());
        assertEquals("posted 3", result.message());
        assertEquals(finishedAt, result.finishedAt());
    }

    @Test
    void failFactoryPreservesFields() {
        Instant finishedAt = Instant.parse("2026-12-09T02:00:00Z");

        WorkerJobResult result = WorkerJobResult.fail("leave-accrual", "db down", finishedAt);

        assertEquals("leave-accrual", result.jobName());
        assertFalse(result.success());
        assertEquals("db down", result.message());
        assertEquals(finishedAt, result.finishedAt());
    }

    @Test
    void twoArgFactoriesFinishNow() {
        Instant before = Instant.now();

        WorkerJobResult ok = WorkerJobResult.ok("job", "done");
        WorkerJobResult fail = WorkerJobResult.fail("job", "nope");

        assertTrue(ok.success());
        assertFalse(fail.success());
        assertNotNull(ok.finishedAt());
        assertFalse(ok.finishedAt().isBefore(before));
        assertFalse(fail.finishedAt().isBefore(before));
    }

    @Test
    void trimsJobNameAndNormalizesNullMessage() {
        WorkerJobResult result = new WorkerJobResult("  job  ", true, null, Instant.now());

        assertEquals("job", result.jobName());
        assertEquals("", result.message());
    }

    @Test
    void rejectsBlankJobNameAndNullFinishedAt() {
        assertThrows(IllegalArgumentException.class,
                () -> new WorkerJobResult(" ", true, "m", Instant.now()));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkerJobResult(null, true, "m", Instant.now()));
        assertThrows(NullPointerException.class,
                () -> new WorkerJobResult("job", true, "m", null));
    }
}
