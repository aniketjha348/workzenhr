package com.workzenhr.platform.infrastructure.mail;

import com.workzenhr.platform.tenant.MailPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence operations for the mail outbox. The store owns timestamps,
 * attempt accounting and backoff scheduling; the worker and the
 * {@link OutboxMailPort} only decide <em>when</em> to call each operation.
 */
@Service
public class MailOutboxStore {

    /** How long a claimed row stays invisible to other concurrent workers. */
    public static final Duration CLAIM_LEASE = Duration.ofMinutes(15);

    private static final int MAX_ERROR_LENGTH = 1000;
    private static final String PENDING = "PENDING";

    private final MailOutboxRepository repository;
    private final Clock clock;

    public MailOutboxStore(MailOutboxRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /** Queues one failed delivery. The first retry is one backoff step away. */
    @Transactional
    public MailOutboxEntry enqueue(MailPort.MailRequest request, String lastError) {
        Instant now = Instant.now(clock);
        MailOutboxEntry entry = new MailOutboxEntry();
        entry.setId(UUID.randomUUID().toString());
        entry.setTenantId(request.tenantId());
        entry.setToAddress(request.to());
        entry.setSubject(request.subject());
        entry.setHtmlBody(request.htmlBody());
        entry.setTextBody(request.textBody());
        entry.setCategory(request.category());
        entry.setStatus(PENDING);
        entry.setAttempts(1);
        entry.setNextAttemptAt(now.plus(MailRetryBackoff.delayFor(1)));
        entry.setLastError(truncate(lastError));
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        return repository.save(entry);
    }

    /** Due PENDING rows for one worker pass (oldest first, bounded). */
    @Transactional(readOnly = true)
    public List<MailOutboxEntry> due(Instant now) {
        return repository.findTop50ByStatusAndNextAttemptAtBeforeOrderByCreatedAtAsc(
                PENDING, now == null ? Instant.now(clock) : now);
    }

    /**
     * Atomically leases one due PENDING row to this worker before the
     * transport call. Runs in its own transaction so the lease is committed
     * before the send starts (same pattern as the webhook delivery claimer).
     * Returns false when the row is missing, no longer due, or another worker
     * already claimed it.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claim(MailOutboxEntry entry, Instant now) {
        if (entry == null || entry.getId() == null || entry.getId().isBlank()) {
            return false;
        }
        Instant at = now == null ? Instant.now(clock) : now;
        return repository.claim(entry.getId(), PENDING, at, at.plus(CLAIM_LEASE)) == 1;
    }

    /** The delivery succeeded: terminal success mark. */
    @Transactional
    public void markSent(MailOutboxEntry entry, Instant now) {
        Instant at = now == null ? Instant.now(clock) : now;
        entry.setStatus("SENT");
        entry.setSentAt(at);
        entry.setLastError(null);
        entry.setUpdatedAt(at);
        repository.save(entry);
    }

    /** The delivery failed but attempts remain: count it and schedule the next. */
    @Transactional
    public void markRetry(MailOutboxEntry entry, String error, Instant now) {
        Instant at = now == null ? Instant.now(clock) : now;
        int attempts = entry.getAttempts() + 1;
        entry.setAttempts(attempts);
        entry.setLastError(truncate(error));
        entry.setNextAttemptAt(at.plus(MailRetryBackoff.delayFor(attempts)));
        entry.setUpdatedAt(at);
        repository.save(entry);
    }

    /** Terminal failure after the attempt cap. */
    @Transactional
    public void markFailed(MailOutboxEntry entry, String error, Instant now) {
        Instant at = now == null ? Instant.now(clock) : now;
        entry.setStatus("FAILED");
        entry.setLastError(truncate(error));
        entry.setUpdatedAt(at);
        repository.save(entry);
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
