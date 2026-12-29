package com.workzenhr.platform.infrastructure.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.tenant.MailPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Outbox store: request mapping, error truncation, retry scheduling, terminal marks. */
class MailOutboxStoreTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    private MailOutboxRepository repository;
    private MailOutboxStore store;

    @BeforeEach
    void setUp() {
        repository = mock(MailOutboxRepository.class);
        store = new MailOutboxStore(repository, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.save(any(MailOutboxEntry.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static MailPort.MailRequest request() {
        return new MailPort.MailRequest("t1", "user@corp.test", "Subject",
                "<p>html</p>", "text", MailPort.INVITATION);
    }

    @Test
    void enqueueMapsTheRequestAndSchedulesTheFirstRetry() {
        MailOutboxEntry entry = store.enqueue(request(), "smtp down");

        assertThat(entry.getId()).isNotBlank();
        assertThat(entry.getTenantId()).isEqualTo("t1");
        assertThat(entry.getToAddress()).isEqualTo("user@corp.test");
        assertThat(entry.getSubject()).isEqualTo("Subject");
        assertThat(entry.getHtmlBody()).isEqualTo("<p>html</p>");
        assertThat(entry.getTextBody()).isEqualTo("text");
        assertThat(entry.getCategory()).isEqualTo(MailPort.INVITATION);
        assertThat(entry.getStatus()).isEqualTo("PENDING");
        assertThat(entry.getAttempts()).isEqualTo(1);
        assertThat(entry.getLastError()).isEqualTo("smtp down");
        assertThat(entry.getNextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(entry.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void enqueueTruncatesTheStoredError() {
        String longError = "x".repeat(1500);

        MailOutboxEntry entry = store.enqueue(request(), longError);

        assertThat(entry.getLastError()).hasSize(1000);
    }

    @Test
    void markRetryIncrementsAndBacksOff() {
        MailOutboxEntry entry = store.enqueue(request(), "first");
        entry.setAttempts(2);

        store.markRetry(entry, "still down", NOW);

        assertThat(entry.getAttempts()).isEqualTo(3);
        assertThat(entry.getLastError()).isEqualTo("still down");
        assertThat(entry.getNextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(20)));
        verify(repository, org.mockito.Mockito.times(2)).save(entry);
    }

    @Test
    void markSentAndMarkFailedAreTerminalMarks() {
        MailOutboxEntry sent = store.enqueue(request(), "first");
        store.markSent(sent, NOW);
        assertThat(sent.getStatus()).isEqualTo("SENT");
        assertThat(sent.getSentAt()).isEqualTo(NOW);
        assertThat(sent.getLastError()).isNull();

        MailOutboxEntry failed = store.enqueue(request(), "first");
        store.markFailed(failed, "gave up", NOW);
        assertThat(failed.getStatus()).isEqualTo("FAILED");
        assertThat(failed.getLastError()).isEqualTo("gave up");
    }

    @Test
    void dueReadsTheOldestPendingRows() {
        store.due(NOW);

        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        verify(repository).findTop50ByStatusAndNextAttemptAtBeforeOrderByCreatedAtAsc(status.capture(), any());
        assertThat(status.getValue()).isEqualTo("PENDING");
    }

    @Test
    void claimLeasesOnlyADuePendingRowAndRejectsInvalidEntries() {
        MailOutboxEntry entry = store.enqueue(request(), "first");
        when(repository.claim(entry.getId(), "PENDING", NOW,
                NOW.plus(MailOutboxStore.CLAIM_LEASE))).thenReturn(1);

        assertThat(store.claim(entry, NOW)).isTrue();

        when(repository.claim(entry.getId(), "PENDING", NOW,
                NOW.plus(MailOutboxStore.CLAIM_LEASE))).thenReturn(0);
        assertThat(store.claim(entry, NOW)).isFalse();

        MailOutboxEntry blankId = entry(" ");
        assertThat(store.claim(null, NOW)).isFalse();
        assertThat(store.claim(blankId, NOW)).isFalse();
        verify(repository, org.mockito.Mockito.times(2)).claim(any(), any(), any(), any());
    }

    private static MailOutboxEntry entry(String id) {
        MailOutboxEntry entry = new MailOutboxEntry();
        entry.setId(id);
        return entry;
    }
}
