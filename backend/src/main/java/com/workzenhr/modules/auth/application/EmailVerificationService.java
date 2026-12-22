package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.MailPort;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Email-verification token lifecycle extracted from {@link AuthServiceImpl}:
 * confirm (hash lookup + expiry + clear) and resend (issue, persist hash,
 * deliver via {@link MailPort}, and report delivery without exposing the raw token.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected dependencies and calls it inside its own transaction, so
 * repository saves join the facade transaction exactly as before (no proxy /
 * self-invocation change).
 *
 * <p>The raw token is only delivered through the configured mail port and is
 * never returned to the browser. A missing/failed mail port is reported as
 * {@code emailSent=false}; the user remains unverified and can retry delivery
 * after the mail configuration is repaired. Token and mail bodies are never logged.
 */
final class EmailVerificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);

    static final Duration EMAIL_TOKEN_TTL = Duration.ofHours(24);

    private final TenantUserRepository tenantUserRepository;
    /** Mail delivery for verification tokens; null in legacy/test construction (= not configured). */
    private final MailPort mailPort;
    /** Optional public base URL used to build the verification link in the mail body; "" when unset. */
    private final String emailVerificationBaseUrl;

    EmailVerificationService(TenantUserRepository tenantUserRepository,
                             MailPort mailPort,
                             String emailVerificationBaseUrl) {
        this.tenantUserRepository = tenantUserRepository;
        this.mailPort = mailPort;
        this.emailVerificationBaseUrl = emailVerificationBaseUrl == null ? "" : emailVerificationBaseUrl;
    }

    EmailVerificationResponse verifyEmail(VerifyEmailRequest request) {
        String raw = request == null ? null : request.token();
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "A verification token is required.");
        }
        TenantUser user = tenantUserRepository
                .findByEmailVerificationTokenHashAndDeletedAtIsNull(EmailVerificationTokens.hash(raw.trim()))
                .orElseThrow(() -> new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "This verification link is invalid or has expired."));
        Instant expiry = user.getEmailVerificationExpiresAt();
        if (expiry == null || !expiry.isAfter(Instant.now())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "This verification link is invalid or has expired.");
        }
        user.setEmailVerified(true);
        user.setEmailVerificationTokenHash(null);
        user.setEmailVerificationExpiresAt(null);
        tenantUserRepository.save(user);
        return new EmailVerificationResponse(true, user.getEmail(), null, false);
    }

    /**
     * Issues a fresh token for {@code user} (hash + expiry persisted), delivers
     * it via {@link MailPort} when configured, and reports delivery status
     * without ever returning the raw token to the caller.
     */
    EmailVerificationResponse resendVerification(TenantUser user) {
        if (user.getEmailVerified() == null || Boolean.TRUE.equals(user.getEmailVerified())) {
            return new EmailVerificationResponse(true, user.getEmail(), null, false);
        }
        String raw = EmailVerificationTokens.generateRawToken();
        user.setEmailVerificationTokenHash(EmailVerificationTokens.hash(raw));
        user.setEmailVerificationExpiresAt(Instant.now().plus(EMAIL_TOKEN_TTL));
        tenantUserRepository.save(user);
        MailPort.MailResult delivery = deliverVerificationMail(user, raw);
        boolean sent = delivery != null && delivery.isSent();
        if (sent && !Boolean.TRUE.equals(user.getEmailVerificationDelivered())) {
            user.setEmailVerificationDelivered(true);
            tenantUserRepository.save(user);
        }
        return new EmailVerificationResponse(false, user.getEmail(), null, sent);
    }

    /**
     * Sends the verification token through {@link MailPort}; returns null when
     * no port is wired. Never logs token/body and never throws: a mail-port
     * failure is reflected as {@code emailSent=false} and does not disclose
     * the token to the caller.
     */
    private MailPort.MailResult deliverVerificationMail(TenantUser user, String rawToken) {
        if (mailPort == null) {
            return null;
        }
        try {
            String link = verificationLink(rawToken);
            String textBody = "Verify your WorkZenHR email address.\n\n"
                    + (link == null
                            ? "Use this verification token:\n" + rawToken + "\n"
                            : "Open this verification link:\n" + link
                                    + "\n\nOr use this verification token:\n" + rawToken + "\n")
                    + "\nThis token expires in 24 hours. If you did not request it, ignore this message.";
            String htmlBody = "<p>Verify your WorkZenHR email address.</p>"
                    + (link == null
                            ? "<p>Use this verification token:</p><p><code>" + escapeHtml(rawToken) + "</code></p>"
                            : "<p><a href=\"" + escapeHtml(link) + "\">Verify your email</a></p>"
                                    + "<p>Or use this verification token:</p><p><code>" + escapeHtml(rawToken) + "</code></p>")
                    + "<p>This token expires in 24 hours. If you did not request it, ignore this message.</p>";
            MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                    user.getTenantId(), user.getEmail(), "Verify your WorkZenHR email",
                    htmlBody, textBody, MailPort.EMAIL_VERIFICATION));
            if (result == null || !result.isSent()) {
                log.warn("Verification mail not sent tenant={} to={} status={} detail={}",
                        user.getTenantId(), user.getEmail(),
                        result == null ? "NO_RESULT" : result.status(),
                        result == null ? "mail port returned no result" : result.detail());
            }
            return result;
        } catch (RuntimeException ex) {
            log.warn("Verification mail delivery failed tenant={} to={} error={}",
                    user.getTenantId(), user.getEmail(), ex.getClass().getSimpleName());
            return null;
        }
    }

    /** Absolute verification link when a base URL is configured, else null (token-only body). */
    private String verificationLink(String rawToken) {
        if (emailVerificationBaseUrl == null || emailVerificationBaseUrl.isBlank()) {
            return null;
        }
        String base = emailVerificationBaseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/verify-email?token="
                + java.net.URLEncoder.encode(rawToken, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
