package com.workzenhr.platform.infrastructure.mail;

import com.workzenhr.platform.tenant.MailDiagnosticsRecorder;
import com.workzenhr.platform.tenant.MailPort;
import jakarta.mail.MessagingException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * SMTP adapter for {@link MailPort} backed by Spring's
 * {@link JavaMailSender} (spring-boot-starter-mail; Jakarta Mail under the
 * hood). Created only by {@link MailPortConfiguration} when mail is
 * explicitly enabled and an SMTP sender + {@code From} address are
 * configured — this class is deliberately not a {@code @Component}, so
 * component scanning alone never activates real sending.
 *
 * <p>Transport failures are returned as {@link MailResult.Status#FAILED},
 * never thrown and never reported as sent. Message bodies are never logged
 * (they can carry verification tokens); the optional
 * {@link MailDiagnosticsRecorder} likewise records routing metadata and
 * result detail only.
 */
public class SmtpMailPortAdapter implements MailPort {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailPortAdapter.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String fromName;
    private final MailDiagnosticsRecorder recorder;

    public SmtpMailPortAdapter(JavaMailSender mailSender, String fromAddress) {
        this(mailSender, fromAddress, null, null);
    }

    public SmtpMailPortAdapter(JavaMailSender mailSender, String fromAddress, String fromName) {
        this(mailSender, fromAddress, fromName, null);
    }

    public SmtpMailPortAdapter(JavaMailSender mailSender, String fromAddress, String fromName,
                               MailDiagnosticsRecorder recorder) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.recorder = recorder;
    }

    @Override
    public MailResult send(MailRequest request) {
        MailResult result = sendMessage(request);
        if (recorder != null) {
            recorder.record(request, result);
        }
        return result;
    }

    private MailResult sendMessage(MailRequest request) {
        String invalid = validate(request);
        if (invalid != null) {
            return MailResult.invalid(invalid);
        }
        if (mailSender == null) {
            return MailResult.notConfigured("no JavaMailSender available; message not sent");
        }
        if (fromAddress == null || fromAddress.isBlank()) {
            return MailResult.notConfigured("mail From address is not configured; message not sent");
        }
        try {
            var message = mailSender.createMimeMessage();
            boolean multipart = request.htmlBody() != null && request.textBody() != null;
            MimeMessageHelper helper = multipart
                    ? new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name())
                    : new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            if (fromName != null && !fromName.isBlank()) {
                helper.setFrom(fromAddress.trim(), fromName.trim());
            } else {
                helper.setFrom(fromAddress.trim());
            }
            helper.setTo(request.to().trim());
            helper.setSubject(request.subject().trim());
            if (multipart) {
                helper.setText(request.textBody(), request.htmlBody());
            } else if (request.htmlBody() != null) {
                helper.setText(request.htmlBody(), true);
            } else {
                helper.setText(request.textBody());
            }
            mailSender.send(message);
            log.info("Mail sent tenant={} to={} subject={} category={}",
                    request.tenantId(), request.to(), request.subject(), request.category());
            return MailResult.sent();
        } catch (MailException | MessagingException | IOException ex) {
            log.warn("Mail send failed tenant={} to={} subject={} category={} error={}",
                    request.tenantId(), request.to(), request.subject(), request.category(),
                    ex.getClass().getSimpleName());
            return MailResult.failed("mail transport failed: " + ex.getClass().getSimpleName()
                    + (ex.getMessage() == null ? "" : ": " + abbreviate(ex.getMessage())));
        }
    }

    /** Shared validation used by both adapters; null when the request is sendable. */
    static String validate(MailRequest request) {
        if (request == null) {
            return "mail request is null";
        }
        if (request.to() == null || request.to().isBlank()) {
            return "recipient (to) is required";
        }
        if (request.subject() == null || request.subject().isBlank()) {
            return "subject is required";
        }
        if ((request.htmlBody() == null || request.htmlBody().isBlank())
                && (request.textBody() == null || request.textBody().isBlank())) {
            return "at least one of htmlBody/textBody is required";
        }
        return null;
    }

    private static String abbreviate(String value) {
        String singleLine = value.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= 200 ? singleLine : singleLine.substring(0, 200);
    }
}
