package com.workzenhr.platform.infrastructure.mail;

import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Daily-ops retry pass for the mail outbox: sends due PENDING rows through
 * the raw transport (never through the outbox decorator, so a failure cannot
 * re-enqueue itself), backs off failures and gives up at
 * {@link MailRetryBackoff#MAX_ATTEMPTS}.
 *
 * <p>Each due row is claimed atomically before the transport call, so
 * overlapping triggers (a queued {@code mail-outbox} job, an admin run, or a
 * second app replica) cannot double-send the same row. A crashed worker's
 * claim lease expires and the row becomes due again (at-least-once delivery).
 */
@Component
public class MailOutboxWorkerJob implements WorkerJobPort {

    public static final String JOB_NAME = "mail-outbox";

    private static final Logger log = LoggerFactory.getLogger(MailOutboxWorkerJob.class);

    private final MailOutboxStore store;
    private final MailPort transport;
    private final Clock clock;

    public MailOutboxWorkerJob(MailOutboxStore store,
                               @Qualifier("mailTransport") MailPort transport,
                               Clock clock) {
        this.store = store;
        this.transport = transport;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    public WorkerJobResult run(WorkerJobContext ctx) {
        if (store == null || transport == null) {
            return WorkerJobResult.ok(JOB_NAME, "no mail outbox store/transport available");
        }
        Instant now = Instant.now(clock);
        List<MailOutboxEntry> due = store.due(now);
        if (due == null || due.isEmpty()) {
            return WorkerJobResult.ok(JOB_NAME, "no queued mail", now);
        }
        int sent = 0;
        int retried = 0;
        int failed = 0;
        int skipped = 0;
        for (MailOutboxEntry entry : due) {
            // A batch can run for a while (slow SMTP); claim with the actual
            // attempt time so the lease and backoff are never computed from a
            // stale batch-start timestamp.
            Instant attemptAt = Instant.now(clock);
            boolean claimed;
            try {
                claimed = store.claim(entry, attemptAt);
            } catch (RuntimeException ex) {
                // A claim failure must not fail the rest of the batch and
                // must never reach the transport (it could double-send).
                log.warn("mail-outbox: claim failed id={} (attemptAt={}) ({})",
                        entry == null ? null : entry.getId(), attemptAt,
                        ex.getClass().getSimpleName());
                skipped++;
                continue;
            }
            if (!claimed) {
                skipped++;
                continue;
            }
            boolean terminal = entry.getAttempts() >= MailRetryBackoff.MAX_ATTEMPTS;
            try {
                MailPort.MailResult result = transport.send(new MailPort.MailRequest(
                        entry.getTenantId(),
                        entry.getToAddress(),
                        entry.getSubject(),
                        entry.getHtmlBody(),
                        entry.getTextBody(),
                        entry.getCategory()));
                if (result != null && result.isSent()) {
                    store.markSent(entry, attemptAt);
                    sent++;
                } else {
                    finishFailure(entry, detail(result), attemptAt, terminal);
                    if (terminal) {
                        failed++;
                    } else {
                        retried++;
                    }
                }
            } catch (RuntimeException ex) {
                finishFailure(entry, message(ex), attemptAt, terminal);
                if (terminal) {
                    failed++;
                } else {
                    retried++;
                }
            }
        }
        String summary = "processed " + due.size() + " queued mail(s): "
                + sent + " sent, " + retried + " retried, " + failed + " failed"
                + (skipped > 0 ? ", " + skipped + " skipped (claimed elsewhere)" : "");
        log.info("mail-outbox: {}", summary);
        return WorkerJobResult.ok(JOB_NAME, summary, now);
    }

    private void finishFailure(MailOutboxEntry entry, String error, Instant now, boolean terminal) {
        if (terminal) {
            store.markFailed(entry, error, now);
        } else {
            store.markRetry(entry, error, now);
        }
    }

    private static String detail(MailPort.MailResult result) {
        if (result == null) {
            return "mail transport returned no result";
        }
        if (result.detail() != null && !result.detail().isBlank()) {
            return result.detail();
        }
        return result.status() == null ? "UNKNOWN" : result.status().name();
    }

    private static String message(RuntimeException ex) {
        String detail = ex.getMessage();
        return detail == null || detail.isBlank() ? ex.getClass().getSimpleName() : detail;
    }
}
