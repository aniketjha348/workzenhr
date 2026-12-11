package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SessionPurgeWorkerJobTest {

    @Test
    void purgesExpiredAndRevokedRowsWithTheDocumentedRetentionWindows() {
        SessionRepository repository = mock(SessionRepository.class);
        when(repository.deleteExpiredBefore(any())).thenReturn(3);
        when(repository.deleteRevokedBefore(any())).thenReturn(5);
        SessionPurgeWorkerJob job = new SessionPurgeWorkerJob(repository);
        Instant startedAt = Instant.parse("2026-12-10T02:00:00Z");

        WorkerJobResult result = job.run(new WorkerJobContext("scheduled", startedAt, "corr-1"));

        ArgumentCaptor<LocalDateTime> expiredCutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> revokedCutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).deleteExpiredBefore(expiredCutoff.capture());
        verify(repository).deleteRevokedBefore(revokedCutoff.capture());

        LocalDateTime startedLocal = LocalDateTime.ofInstant(startedAt, ZoneOffset.UTC);
        assertEquals(startedLocal.minusDays(SessionPurgeWorkerJob.EXPIRED_RETENTION_DAYS),
                expiredCutoff.getValue());
        assertEquals(startedLocal.minusDays(SessionPurgeWorkerJob.REVOKED_RETENTION_DAYS),
                revokedCutoff.getValue());

        assertTrue(result.success());
        assertEquals(SessionPurgeWorkerJob.JOB_NAME, result.jobName());
        assertTrue(result.message().contains("3 expired"));
        assertTrue(result.message().contains("5 revoked"));
    }

    @Test
    void zeroDeletionsIsStillASuccessfulRun() {
        SessionRepository repository = mock(SessionRepository.class);
        SessionPurgeWorkerJob job = new SessionPurgeWorkerJob(repository);

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(Instant.now()));

        assertTrue(result.success());
        assertTrue(result.message().contains("0 expired"));
    }

    @Test
    void nullContextFallsBackToNowInsteadOfFailing() {
        SessionRepository repository = mock(SessionRepository.class);
        SessionPurgeWorkerJob job = new SessionPurgeWorkerJob(repository);

        WorkerJobResult result = job.run(null);

        assertTrue(result.success());
        verify(repository).deleteExpiredBefore(any());
        verify(repository).deleteRevokedBefore(any());
    }
}
