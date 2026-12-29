package com.workzenhr.platform.infrastructure.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Retry worker: sends due rows, backs off failures, gives up at the cap. */
class MailOutboxWorkerJobTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    private MailOutboxStore store;
    private MailPort transport;
    private MailOutboxWorkerJob job;

    @BeforeEach
    void setUp() {
        store = mock(MailOutboxStore.class);
        transport = mock(MailPort.class);
        when(store.claim(any(), any())).thenReturn(true);
        job = new MailOutboxWorkerJob(store, transport, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static MailOutboxEntry entry(String to, int attempts) {
        MailOutboxEntry entry = new MailOutboxEntry();
        entry.setId("outbox-" + to);
        entry.setTenantId("t1");
        entry.setToAddress(to);
        entry.setSubject("Subject");
        entry.setTextBody("text");
        entry.setCategory(MailPort.INVITATION);
        entry.setStatus("PENDING");
        entry.setAttempts(attempts);
        return entry;
    }

    @Test
    void sendsDueRowsAndBacksOffFailures() {
        MailOutboxEntry sending = entry("send@corp.test", 1);
        MailOutboxEntry retrying = entry("retry@corp.test", 2);
        when(store.due(NOW)).thenReturn(List.of(sending, retrying));
        when(transport.send(any())).thenAnswer(invocation -> {
            MailPort.MailRequest request = invocation.getArgument(0);
            return request.to().startsWith("send@")
                    ? MailPort.MailResult.sent()
                    : MailPort.MailResult.failed("smtp down");
        });

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("1 sent").contains("1 retried").contains("0 failed");
        verify(store).markSent(sending, NOW);
        verify(store).markRetry(retrying, "smtp down", NOW);
    }

    @Test
    void givesUpAtTheAttemptCap() {
        MailOutboxEntry capped = entry("capped@corp.test", MailRetryBackoff.MAX_ATTEMPTS);
        when(store.due(NOW)).thenReturn(List.of(capped));
        when(transport.send(any())).thenReturn(MailPort.MailResult.failed("smtp down"));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.message()).contains("1 failed");
        verify(store).markFailed(capped, "smtp down", NOW);
    }

    @Test
    void transportExceptionIsARetryNotAJobFailure() {
        MailOutboxEntry entry = entry("boom@corp.test", 1);
        when(store.due(NOW)).thenReturn(List.of(entry));
        when(transport.send(any())).thenThrow(new IllegalStateException("connection reset"));

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("1 retried");
        verify(store).markRetry(entry, "connection reset", NOW);
    }

    @Test
    void noQueuedMailIsAnHonestNoOp() {
        when(store.due(NOW)).thenReturn(List.of());

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("no queued mail");
    }

    @Test
    void skipsRowsAnotherWorkerAlreadyClaimed() {
        MailOutboxEntry taken = entry("taken@corp.test", 1);
        when(store.due(NOW)).thenReturn(List.of(taken));
        when(store.claim(taken, NOW)).thenReturn(false);

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("0 sent").contains("1 skipped (claimed elsewhere)");
        verify(transport, org.mockito.Mockito.never()).send(any());
        verify(store, org.mockito.Mockito.never()).markSent(any(), any());
    }

    @Test
    void aClaimFailureSkipsTheRowWithoutSendingAndContinuesTheBatch() {
        MailOutboxEntry broken = entry("broken@corp.test", 1);
        MailOutboxEntry healthy = entry("healthy@corp.test", 1);
        when(store.due(NOW)).thenReturn(List.of(broken, healthy));
        when(store.claim(broken, NOW)).thenThrow(new IllegalStateException("db hiccup"));
        when(store.claim(healthy, NOW)).thenReturn(true);
        when(transport.send(any())).thenReturn(MailPort.MailResult.sent());

        WorkerJobResult result = job.run(WorkerJobContext.scheduled(NOW));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("1 sent").contains("1 skipped (claimed elsewhere)");
        verify(transport, org.mockito.Mockito.times(1)).send(any());
        verify(store).markSent(healthy, NOW);
    }
}
