package com.workzenhr.platform.infrastructure.mail;

import com.workzenhr.platform.tenant.MailDiagnosticsRecorder;
import com.workzenhr.platform.tenant.MailPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fail-closed fallback {@link MailPort} used whenever real mail is not
 * configured ({@code workzenhr.mail.enabled=false}, no SMTP host/sender, or
 * no {@code From} address).
 *
 * <p>It logs only routing metadata (tenant, recipient, subject, category) —
 * never the message body, which may carry secrets such as verification
 * tokens — and always returns
 * {@link MailResult.Status#NOT_CONFIGURED}. It must never be mistaken for a
 * successful send: callers keep their honest out-of-band behaviour (e.g.
 * auth still returns the raw verification token exactly once).
 */
public class LogOnlyMailPortAdapter implements MailPort {

    private static final Logger log = LoggerFactory.getLogger(LogOnlyMailPortAdapter.class);

    public static final String NOT_CONFIGURED_DETAIL =
            "mail is not configured (workzenhr.mail.enabled/smtp); message not sent";

    private final MailDiagnosticsRecorder recorder;

    public LogOnlyMailPortAdapter() {
        this(null);
    }

    public LogOnlyMailPortAdapter(MailDiagnosticsRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public MailResult send(MailRequest request) {
        MailResult result = sendInternal(request);
        if (recorder != null) {
            recorder.record(request, result);
        }
        return result;
    }

    private MailResult sendInternal(MailRequest request) {
        String invalid = SmtpMailPortAdapter.validate(request);
        if (invalid != null) {
            return MailResult.invalid(invalid);
        }
        log.warn("Mail NOT_CONFIGURED — suppressing message tenant={} to={} subject={} category={} "
                        + "(body intentionally not logged)",
                request.tenantId(), request.to(), request.subject(), request.category());
        return MailResult.notConfigured(NOT_CONFIGURED_DETAIL);
    }
}
