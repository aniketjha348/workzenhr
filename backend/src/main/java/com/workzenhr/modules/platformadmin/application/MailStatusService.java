package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.platform.tenant.MailDiagnosticsRecorder;
import com.workzenhr.platform.tenant.MailPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Platform-console mail diagnostics and operator test-send over the
 * foundation {@link MailPort}.
 *
 * <p>Status is read from {@link MailDiagnosticsRecorder} (effective adapter
 * and non-secret connection config plus recent attempts). Test-send invokes
 * the real configured {@code MailPort} and returns its result verbatim —
 * an unconfigured deployment reports {@code NOT_CONFIGURED}, never fakes
 * {@code SENT}. Every test-send writes one platform audit log row with the
 * masked recipient and result; message bodies and credentials are never
 * stored.
 */
@Service
@Transactional(readOnly = true)
public class MailStatusService {

    public static final String TEST_SUBJECT = "WorkZen HR mail delivery test";
    public static final String TEST_CATEGORY = "MAIL_TEST";

    private final MailDiagnosticsRecorder recorder;
    private final MailPort mailPort;
    private final PlatformAuditLogRepository platformAuditLogRepository;

    public MailStatusService(MailDiagnosticsRecorder recorder,
                             MailPort mailPort,
                             PlatformAuditLogRepository platformAuditLogRepository) {
        this.recorder = recorder;
        this.mailPort = mailPort;
        this.platformAuditLogRepository = platformAuditLogRepository;
    }

    public MailStatusDto status() {
        MailDiagnosticsRecorder.Snapshot snapshot = recorder.snapshot();
        List<MailAttemptDto> attempts = snapshot.recentAttempts().stream()
                .map(attempt -> new MailAttemptDto(
                        attempt.at(), attempt.status(), attempt.category(),
                        attempt.to(), attempt.subject(), attempt.detail()))
                .toList();
        return new MailStatusDto(snapshot.adapter(), snapshot.enabled(),
                snapshot.fromAddress(), snapshot.smtpHost(), snapshot.smtpPort(), attempts);
    }

    @Transactional
    public MailTestResultDto sendTest(PlatformActorContextDto actor,
                                      MailTestEmailRequestDto body,
                                      String ip) {
        String recipient = body == null || body.to() == null ? "" : body.to().trim();
        if (recipient.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Recipient email is required.");
        }
        String bodyText = "This is a test email from the WorkZen HR platform console "
                + "to confirm outbound mail delivery.";
        MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                null, recipient, TEST_SUBJECT,
                "<p>" + bodyText + "</p>", bodyText, TEST_CATEGORY));
        String status = result == null || result.status() == null
                ? "FAILED" : result.status().name();
        String detail = result == null ? null : result.detail();
        String masked = maskRecipient(recipient);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("to", masked);
        metadata.put("status", status);
        metadata.put("detail", detail);
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "platform.mail_test_email",
                "PLATFORM_MAIL", null,
                "Mail delivery test to " + masked + " returned " + status + ".",
                PlatformAuditLogs.metadata(metadata), ip);
        return new MailTestResultDto(status, detail);
    }

    /** Masks the local part while keeping the domain readable for audit. */
    static String maskRecipient(String recipient) {
        int at = recipient.indexOf('@');
        if (at <= 0) {
            return recipient.length() <= 1 ? "***" : recipient.charAt(0) + "***";
        }
        return recipient.charAt(0) + "***" + recipient.substring(at);
    }
}
