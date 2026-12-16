package com.workzenhr.modules.attendance.biometric.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.biometric.domain.BiometricRawEvent;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

class BiometricRawPurgeWorkerJobTest {

    private static WorkerJobContext ctx(Instant startedAt) {
        return new WorkerJobContext("scheduled", startedAt, "corr-1");
    }

    @Test
    void purgesInBatchesAndReportsCount() {
        BiometricRawEventRepository repo = mock(BiometricRawEventRepository.class);
        Instant startedAt = Instant.parse("2026-12-09T02:00:00Z");
        Instant cutoff = startedAt.minus(Duration.ofDays(30));

        BiometricRawEvent a = new BiometricRawEvent();
        a.setId("r1");
        BiometricRawEvent b = new BiometricRawEvent();
        b.setId("r2");

        // First page full (500) -> second page partial (2) -> done.
        List<BiometricRawEvent> fullPage =
                java.util.stream.IntStream.rangeClosed(1, 500).mapToObj(i -> {
                    BiometricRawEvent e = new BiometricRawEvent();
                    e.setId("r" + i);
                    return e;
                }).toList();
        when(repo.findPurgeCandidates(eq(cutoff), any(Pageable.class)))
                .thenReturn(fullPage, List.of(a, b));
        when(repo.clearRawPayloads(any(), eq(cutoff))).thenReturn(500, 2);

        BiometricRawPurgeWorkerJob job = new BiometricRawPurgeWorkerJob(repo);
        WorkerJobResult result = job.run(ctx(startedAt));

        assertTrue(result.success());
        assertEquals("biometric-raw-purge", result.jobName());
        assertTrue(result.message().contains("502"), result.message());
        verify(repo, times(2)).findPurgeCandidates(eq(cutoff), any(Pageable.class));

        ArgumentCaptor<List<String>> ids = ArgumentCaptor.forClass(List.class);
        verify(repo, times(2)).clearRawPayloads(ids.capture(), eq(cutoff));
        assertEquals(500, ids.getAllValues().get(0).size());
        assertEquals(List.of("r1", "r2"), ids.getAllValues().get(1));
    }

    @Test
    void emptyCandidatesReportsZero() {
        BiometricRawEventRepository repo = mock(BiometricRawEventRepository.class);
        when(repo.findPurgeCandidates(any(), any(Pageable.class))).thenReturn(List.of());

        WorkerJobResult result = new BiometricRawPurgeWorkerJob(repo)
                .run(ctx(Instant.parse("2026-12-09T02:00:00Z")));

        assertTrue(result.success());
        assertTrue(result.message().contains("0"), result.message());
        verify(repo, times(0)).clearRawPayloads(any(), any());
    }

    @Test
    void zeroClearedStopsLoop() {
        BiometricRawEventRepository repo = mock(BiometricRawEventRepository.class);
        BiometricRawEvent e = new BiometricRawEvent();
        e.setId("r1");
        when(repo.findPurgeCandidates(any(), any(Pageable.class))).thenReturn(List.of(e));
        when(repo.clearRawPayloads(any(), any())).thenReturn(0);

        WorkerJobResult result = new BiometricRawPurgeWorkerJob(repo)
                .run(ctx(Instant.parse("2026-12-09T02:00:00Z")));

        assertTrue(result.success());
        assertTrue(result.message().contains("0"), result.message());
        verify(repo, times(1)).findPurgeCandidates(any(), any(Pageable.class));
    }

    @Test
    void jobNameIsBiometricRawPurge() {
        BiometricRawEventRepository repo = mock(BiometricRawEventRepository.class);
        assertEquals("biometric-raw-purge", new BiometricRawPurgeWorkerJob(repo).jobName());
        assertFalse(new BiometricRawPurgeWorkerJob(repo).jobName().isBlank());
    }
}
