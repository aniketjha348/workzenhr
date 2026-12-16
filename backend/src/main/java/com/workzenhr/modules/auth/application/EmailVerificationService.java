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
 * deliver via {@link MailPort}, decide whether the raw token may be returned).
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected dependencies and calls it inside its own transaction, so
 * repository saves join the facade transaction exactly as before (no proxy /
 * self-invocation change).
 *
 * <p>Mail semantics preserved exactly: the raw token is withheld (null in the
 * response) iff the mail result is {@code SENT}; a null/absent port, a
 * non-SENT result ({@code NOT_CONFIGURED}/{@code FAILED}/{@code INVALID}, or a
 * null result) and a throwing port all degrade to returning the raw token
 * once for out-of-band delivery. Token and mail bodies are never logged.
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
        return new EmailVerificationResponse(true, user.getEmail(), null);
    }

    /**
     * Issues a fresh token for {@code user} (hash + expiry persisted), delivers
     * it via {@link MailPort} when configured, and builds the response: raw
     * token null iff the delivery result is {@code SENT}.
     */
    EmailVerificationResponse resendVerification(TenantUser user) {
        String raw = EmailVerificationTokens.generateRawToken();
        user.setEmailVerificationTokenHash(EmailVerificationTokens.hash(raw));
        user.setEmailVerificationExpiresAt(Instant.now().plus(EMAIL_TOKEN_TTL));
        tenantUserRepository.save(user);
        // Workstream 4: deliver via the foundation MailPort when mail is configured.
        // Response SHAPE is unchanged (verified/email/token). When the port
        // reports SENT the raw token is withheld (it travelled by email);
        // when mail is not configured / failed / absent (legacy construction)
        // the RAW token is still returned exactly once for out-of-band
        // delivery — today's Wave AE behaviour — and nothing is faked as sent.
        MailPort.MailResult delivery = deliverVerificationMail(user, raw);
        boolean sent = delivery != null && delivery.isSent();
        return new EmailVerificationResponse(Boolean.TRUE.equals(user.getEmailVerified()), user.getEmail(),
                sent ? null : raw);
    }

    /**
     * Sends the verification token through {@link MailPort}; returns null when
     * no port is wired (legacy/test construction). Never logs token/body and
     * never throws: a mail-port failure degrades to the out-of-band token
     * return in {@link #resendVerification(TenantUser)} instead of failing
     * the request.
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
