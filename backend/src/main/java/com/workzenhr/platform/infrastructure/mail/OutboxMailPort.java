package com.workzenhr.platform.infrastructure.mail;

import com.workzenhr.platform.tenant.MailPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link MailPort} decorator that persists retryable failures.
 *
 * <p>Delivery stays synchronous: the transport result is returned unchanged,
 * so callers keep their honesty guarantees (a verification mail's delivered
 * flag is still set only on a real {@code SENT}). Only a transport
 * {@code FAILED} result for non-credential mail is queued for the
 * {@link MailOutboxWorkerJob}; credential mail (verification/reset) is never
 * queued because its one-time token flow depends on the synchronous outcome.
 */
public class OutboxMailPort implements MailPort {

    private static final Logger log = LoggerFactory.getLogger(OutboxMailPort.class);

    private final MailPort transport;
    private final MailOutboxStore store;

    public OutboxMailPort(MailPort transport, MailOutboxStore store) {
        this.transport = transport;
        this.store = store;
    }

    @Override
    public MailResult send(MailRequest request) {
        MailResult result = transport.send(request);
        if (result != null
                && result.status() == MailResult.Status.FAILED
                && isRetryable(request)) {
            try {
                store.enqueue(request, result.detail());
            } catch (RuntimeException ex) {
                // Durability is best-effort: the send already failed, and a
                // storage problem must never turn it into a success.
                log.warn("Mail outbox enqueue failed category={} (delivery already failed)",
                        request == null ? null : request.category(), ex);
            }
        }
        return result;
    }

    /** Credential mail stays synchronous by design (delivery-aware flags). */
    private static boolean isRetryable(MailRequest request) {
        String category = request == null ? null : request.category();
        return !MailPort.EMAIL_VERIFICATION.equals(category)
                && !MailPort.PASSWORD_RESET.equals(category);
    }
}
