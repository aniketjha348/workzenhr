package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Optional email OTP as a tenant second sign-in factor (competitor parity:
 * greytHR/Zoho-style admin-configurable email OTP, disabled by default).
 *
 * <p>Policy:
 * <ul>
 *   <li>Enabled only when the platform feature map has {@code emailOtpLogin =
 *       true}. Absent/false = the feature is off and login behaves exactly as
 *       before. An unreadable settings source is treated as off (documented
 *       default-off fallback; password + TOTP checks are unaffected).</li>
 *   <li>Applies only to users with a verified email and no enrolled TOTP
 *       authenticator - TOTP is the stronger factor and keeps precedence.</li>
 *   <li>One challenge per user row: 6-digit code, SHA-256 hash at rest,
 *       10-minute expiry, 5 wrong attempts, 60-second resend cooldown. The
 *       code is cleared on success, expiry or attempt exhaustion.</li>
 *   <li>If the mail transport cannot accept the message, the challenge is
 *       cleared and the caller gets 503 {@code EMAIL_OTP_UNAVAILABLE} - a
 *       user is never left with a code they cannot receive.</li>
 * </ul>
 *
 * <p>The code and mail body are never logged.
 */
@Service
public class LoginEmailOtpService {

    /** Platform feature-map key that turns email OTP sign-in on. */
    public static final String FEATURE_KEY = "emailOtpLogin";

    static final Duration TTL = Duration.ofMinutes(10);
    static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;

    private static final Logger log = LoggerFactory.getLogger(LoginEmailOtpService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TenantUserRepository tenantUserRepository;
    private final MailPort mailPort;
    private final PlatformSettingsPort platformSettingsPort;

    @Autowired
    public LoginEmailOtpService(TenantUserRepository tenantUserRepository,
                                MailPort mailPort,
                                PlatformSettingsPort platformSettingsPort) {
        this.tenantUserRepository = tenantUserRepository;
        this.mailPort = mailPort;
        this.platformSettingsPort = platformSettingsPort;
    }

    /** Test/legacy construction: feature off, no mail. */
    public LoginEmailOtpService() {
        this(null, null, null);
    }

    /** True when the platform admin enabled email OTP sign-in. */
    public boolean enabled() {
        if (platformSettingsPort == null) {
            return false;
        }
        try {
            return platformSettingsPort.currentSettings()
                    .map(PlatformSettingsData::features)
                    .map(features -> features != null
                            && Boolean.TRUE.equals(features.get(FEATURE_KEY)))
                    .orElse(false);
        } catch (RuntimeException ex) {
            // Default-off policy: a settings outage must not lock everyone out.
            log.warn("Email OTP setting unavailable; treating email OTP as disabled: {}",
                    ex.getMessage());
            return false;
        }
    }

    /** The feature applies to verified users without an enrolled TOTP factor. */
    public boolean required(TenantUser user) {
        return user != null
                && !Boolean.TRUE.equals(user.getTotpEnabled())
                && Boolean.TRUE.equals(user.getEmailVerified())
                && enabled();
    }

    /**
     * Issues (or re-issues after the cooldown) a challenge and mails the code.
     * Within the cooldown the existing still-valid code is kept and no mail is
     * sent again. Throws 503 when the mail cannot be sent.
     */
    public void issue(TenantUser user) {
        if (user == null) {
            return;
        }
        Instant now = Instant.now();
        boolean recentlySent = user.getLoginOtpSentAt() != null
                && user.getLoginOtpSentAt().plus(RESEND_COOLDOWN).isAfter(now)
                && user.getLoginOtpHash() != null
                && user.getLoginOtpExpiresAt() != null
                && user.getLoginOtpExpiresAt().isAfter(now);
        if (recentlySent) {
            return;
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        user.setLoginOtpHash(EmailVerificationTokens.hash(code));
        user.setLoginOtpExpiresAt(now.plus(TTL));
        user.setLoginOtpAttempts(0);
        user.setLoginOtpSentAt(now);
        save(user);

        MailPort.MailResult result = null;
        if (mailPort != null) {
            try {
                result = mailPort.send(new MailPort.MailRequest(
                        user.getTenantId(), user.getEmail(),
                        "Your WorkZenHR sign-in code",
                        "<p>Your WorkZenHR sign-in code is <strong>" + code + "</strong>.</p>"
                                + "<p>It expires in 10 minutes. If you did not try to sign in, "
                                + "ignore this message and consider changing your password.</p>",
                        "Your WorkZenHR sign-in code is " + code + ".\n"
                                + "It expires in 10 minutes. If you did not try to sign in, "
                                + "ignore this message and consider changing your password.",
                        MailPort.EMAIL_VERIFICATION));
            } catch (RuntimeException ex) {
                result = null;
            }
        }
        if (result == null || !result.isSent()) {
            // Never leave a challenge the user cannot receive.
            clear(user);
            save(user);
            log.warn("Email OTP could not be delivered tenant={} status={}",
                    user.getTenantId(), result == null ? "NO_MAIL_PORT" : result.status());
            throw new BusinessException("EMAIL_OTP_UNAVAILABLE", 503,
                    "We could not send a sign-in code. Email delivery may not be configured - "
                            + "contact your workspace administrator.");
        }
    }

    /**
     * Verifies one code: constant-time hash compare, expiry and attempt cap.
     * A wrong/expired code throws the generic 401 (the account lockout is the
     * caller's job); the challenge is cleared on success or exhaustion.
     */
    public void verify(TenantUser user, String code) {
        Instant now = Instant.now();
        String storedHash = user == null ? null : user.getLoginOtpHash();
        Instant expiresAt = user == null ? null : user.getLoginOtpExpiresAt();
        int attempts = user == null || user.getLoginOtpAttempts() == null
                ? 0 : user.getLoginOtpAttempts();
        if (storedHash == null || expiresAt == null || !expiresAt.isAfter(now)
                || attempts >= MAX_ATTEMPTS) {
            clear(user);
            save(user);
            throw invalidCode();
        }
        if (code == null || !EmailVerificationTokens.matches(code.trim(), storedHash)) {
            user.setLoginOtpAttempts(attempts + 1);
            if (attempts + 1 >= MAX_ATTEMPTS) {
                clear(user);
            }
            save(user);
            throw invalidCode();
        }
        clear(user);
        save(user);
    }

    private static void clear(TenantUser user) {
        if (user == null) {
            return;
        }
        user.setLoginOtpHash(null);
        user.setLoginOtpExpiresAt(null);
        user.setLoginOtpAttempts(0);
        user.setLoginOtpSentAt(null);
    }

    private void save(TenantUser user) {
        if (tenantUserRepository != null) {
            tenantUserRepository.save(user);
        }
    }

    private static BusinessException invalidCode() {
        return new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                "The sign-in code is invalid or has expired.");
    }
}
