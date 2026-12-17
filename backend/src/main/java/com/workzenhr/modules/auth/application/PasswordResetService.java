package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Self-service password reset lifecycle (issue #32):
 * <ul>
 *   <li>{@link #requestReset} accepts an email and never reveals whether an
 *       account exists (same neutral response for unknown, disabled, ambiguous
 *       or rate-limited-after-check cases). For a live active account it
 *       stores only the SHA-256 hash of a fresh 256-bit token with a 30-minute
 *       expiry and delivers the raw token by email through {@link MailPort}.</li>
 *   <li>{@link #confirmReset} validates the token (hash, expiry, tenant scope,
 *       active status), enforces password strength, replaces the password
 *       hash, clears the token (single use), resets lockout state and revokes
 *       every live session for the account. Tenant resets are written to the
 *       tenant audit log; platform resets emit a structured audit log line.</li>
 * </ul>
 *
 * <p>Deliberately a plain package-private helper (not a Spring bean, not
 * {@code @Transactional}), instantiated by {@code AuthServiceImpl} so all
 * repository writes join the facade transaction.
 */
final class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    /** Reset link lifetime: long enough for mail delivery, short enough to limit exposure. */
    static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(30);

    static final String GENERIC_RESPONSE_MESSAGE =
            "If an account exists for that email, we've sent password reset instructions.";
    static final String RESET_SUCCESS_MESSAGE =
            "Your password has been reset. Sign in with your new password.";
    static final String INVALID_TOKEN_MESSAGE =
            "This password reset link is invalid or has expired.";

    static final String AUDIT_REQUESTED = "auth.password_reset.requested";
    static final String AUDIT_COMPLETED = "auth.password_reset.completed";

    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;
    private final PasswordHasher passwordHasher;
    private final MailPort mailPort;
    private final String resetBaseUrl;
    private final String verificationBaseUrl;
    private final String adminHost;
    private final AuthSessionIssuer authSessionIssuer;
    private final TenantAuditPort tenantAuditPort;
    private LoginRateLimiter rateLimiter;

    PasswordResetService(TenantUserRepository tenantUserRepository,
                         PlatformUserRepository platformUserRepository,
                         PasswordHasher passwordHasher,
                         MailPort mailPort,
                         String resetBaseUrl,
                         String verificationBaseUrl,
                         String adminHost,
                         AuthSessionIssuer authSessionIssuer,
                         TenantAuditPort tenantAuditPort) {
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
        this.passwordHasher = passwordHasher;
        this.mailPort = mailPort;
        this.resetBaseUrl = resetBaseUrl == null ? "" : resetBaseUrl.trim();
        this.verificationBaseUrl = verificationBaseUrl == null ? "" : verificationBaseUrl.trim();
        this.adminHost = adminHost == null ? "" : adminHost.trim();
        this.authSessionIssuer = authSessionIssuer;
        this.tenantAuditPort = tenantAuditPort;
    }

    /** Optional per-email throttle; null in minimal/test wiring. */
    void setRateLimiter(LoginRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    ForgotPasswordResponse requestReset(ForgotPasswordRequest request, AuthAttemptContext context) {
        String email = normalizeEmail(request == null ? null : request.email());
        if (email.isEmpty()) {
            return new ForgotPasswordResponse(true, GENERIC_RESPONSE_MESSAGE);
        }
        enforceEmailThrottle(context, email);

        Optional<TenantContext> hostTenant = TenantContextHolder.get();
        if (hostTenant.isPresent()) {
            // Tenant host: only that tenant's live, ACTIVE account is eligible.
            // RLS and this explicit tenant filter both keep the lookup scoped.
            tenantUserRepository
                    .findByTenantIdAndEmailAndDeletedAtIsNull(hostTenant.get().tenantId(), email)
                    .filter(PasswordResetService::isActive)
                    .ifPresent(user -> issueTenantReset(user, hostTenant.get(), context));
            return new ForgotPasswordResponse(true, GENERIC_RESPONSE_MESSAGE);
        }

        // Host-unbound (platform console, apex/local sandbox): platform account
        // first, otherwise a single unambiguous active tenant account.
        Optional<PlatformUser> platform = platformUserRepository
                .findByEmailAndDeletedAtIsNull(email)
                .filter(PasswordResetService::isActive);
        if (platform.isPresent()) {
            issuePlatformReset(platform.get(), context);
            return new ForgotPasswordResponse(true, GENERIC_RESPONSE_MESSAGE);
        }

        List<TenantUser> candidates = tenantUserRepository.findByEmailAndDeletedAtIsNull(email);
        List<TenantUser> active = candidates == null ? List.of()
                : candidates.stream().filter(PasswordResetService::isActive).toList();
        if (active.size() == 1) {
            // Unbound sandbox: no host tenant to scope by; only an unambiguous
            // single active account is eligible (multiple tenants with the same
            // email must reset from their own workspace host).
            issueTenantReset(active.get(0), null, context);
        }
        return new ForgotPasswordResponse(true, GENERIC_RESPONSE_MESSAGE);
    }

    ResetPasswordResponse confirmReset(ResetPasswordRequest request, AuthAttemptContext context) {
        String rawToken = request == null || request.token() == null ? "" : request.token().trim();
        if (rawToken.isEmpty()) {
            throw invalidToken();
        }
        String tokenHash = EmailVerificationTokens.hash(rawToken);
        Instant now = Instant.now();

        Optional<TenantContext> hostTenant = TenantContextHolder.get();
        if (hostTenant.isPresent()) {
            // Password-reset links for tenant accounts are only valid on that
            // tenant's own host: a token from tenant A must not be redeemable
            // while the request is bound to tenant B.
            TenantUser user = tenantUserRepository
                    .findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                            hostTenant.get().tenantId(), tokenHash)
                    .filter(PasswordResetService::isActive)
                    .filter(candidate -> tokenValid(candidate.getPasswordResetExpiresAt(), now))
                    .orElseThrow(PasswordResetService::invalidToken);
            completeTenantReset(user, request.newPassword(), context);
            return new ResetPasswordResponse(true, RESET_SUCCESS_MESSAGE);
        }

        Optional<PlatformUser> platform = platformUserRepository
                .findByPasswordResetTokenHashAndDeletedAtIsNull(tokenHash)
                .filter(PasswordResetService::isActive)
                .filter(candidate -> tokenValid(candidate.getPasswordResetExpiresAt(), now));
        if (platform.isPresent()) {
            completePlatformReset(platform.get(), request.newPassword(), context);
            return new ResetPasswordResponse(true, RESET_SUCCESS_MESSAGE);
        }

        TenantUser tenantUser = tenantUserRepository
                .findByPasswordResetTokenHashAndDeletedAtIsNull(tokenHash)
                .filter(PasswordResetService::isActive)
                .filter(candidate -> tokenValid(candidate.getPasswordResetExpiresAt(), now))
                .orElseThrow(PasswordResetService::invalidToken);
        completeTenantReset(tenantUser, request.newPassword(), context);
        return new ResetPasswordResponse(true, RESET_SUCCESS_MESSAGE);
    }

    // -- issuing tokens -----------------------------------------------------

    private void enforceEmailThrottle(AuthAttemptContext context, String email) {
        if (rateLimiter == null) {
            return;
        }
        String host = context == null || context.host() == null
                ? "unknown"
                : context.host().trim().toLowerCase(Locale.ROOT);
        String key = "password-reset|" + host + "|" + email;
        if (!rateLimiter.tryAcquire(key)) {
            throw new BusinessException("RATE_LIMITED", 429,
                    "Too many password reset requests. Please try again later.");
        }
    }

    private void issueTenantReset(TenantUser user, TenantContext hostTenant, AuthAttemptContext context) {
        String rawToken = EmailVerificationTokens.generateRawToken();
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(rawToken));
        user.setPasswordResetExpiresAt(Instant.now().plus(RESET_TOKEN_TTL));
        tenantUserRepository.save(user);

        String link = tenantResetLink(hostTenant, rawToken);
        deliverResetMail(user.getTenantId(), user.getEmail(), link, rawToken);
        auditTenant(user, AUDIT_REQUESTED, "Password reset requested", context);
    }

    private void issuePlatformReset(PlatformUser user, AuthAttemptContext context) {
        String rawToken = EmailVerificationTokens.generateRawToken();
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(rawToken));
        user.setPasswordResetExpiresAt(Instant.now().plus(RESET_TOKEN_TTL));
        platformUserRepository.save(user);

        String link = platformResetLink(rawToken);
        deliverResetMail(null, user.getEmail(), link, rawToken);
        auditPlatform(user, AUDIT_REQUESTED, context);
    }

    // -- completing resets --------------------------------------------------

    private void completeTenantReset(TenantUser user, String newPassword, AuthAttemptContext context) {
        PasswordChangeService.assertPasswordStrength(newPassword);
        assertDiffersFromCurrent(newPassword, user.getPasswordHash());
        user.setPasswordHash(passwordHasher.hash(newPassword));
        user.setPasswordResetTokenHash(null);
        user.setPasswordResetExpiresAt(null);
        user.setMustChangePassword(false);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        tenantUserRepository.save(user);
        authSessionIssuer.revokeAllSessions(SessionScope.TENANT, user.getId());
        auditTenant(user, AUDIT_COMPLETED, "Password reset completed", context);
    }

    private void completePlatformReset(PlatformUser user, String newPassword, AuthAttemptContext context) {
        PasswordChangeService.assertPasswordStrength(newPassword);
        assertDiffersFromCurrent(newPassword, user.getPasswordHash());
        user.setPasswordHash(passwordHasher.hash(newPassword));
        user.setPasswordResetTokenHash(null);
        user.setPasswordResetExpiresAt(null);
        user.setMustChangePassword(false);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        platformUserRepository.save(user);
        authSessionIssuer.revokeAllSessions(SessionScope.PLATFORM, user.getId());
        auditPlatform(user, AUDIT_COMPLETED, context);
    }

    private void assertDiffersFromCurrent(String newPassword, String currentHash) {
        if (passwordHasher.matches(newPassword, currentHash)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "New password must differ from the current password.");
        }
    }

    // -- mail ---------------------------------------------------------------

    private void deliverResetMail(String tenantId, String email, String link, String rawToken) {
        if (mailPort == null) {
            log.warn("Password reset mail not sent tenant={} to={} status=NO_PORT", tenantId, email);
            return;
        }
        try {
            String textBody = "We received a request to reset your WorkZenHR password.\n\n"
                    + (link == null
                            ? "Use this reset token:\n" + rawToken + "\n"
                            : "Open this link to choose a new password:\n" + link + "\n"
                                    + "\nOr use this reset token:\n" + rawToken + "\n")
                    + "\nThis link expires in 30 minutes and can be used once. "
                    + "If you did not request a password reset, you can ignore this message.";
            String htmlBody = "<p>We received a request to reset your WorkZenHR password.</p>"
                    + (link == null
                            ? "<p>Use this reset token:</p><p><code>" + escapeHtml(rawToken) + "</code></p>"
                            : "<p><a href=\"" + escapeHtml(link) + "\">Choose a new password</a></p>"
                                    + "<p>Or use this reset token:</p><p><code>" + escapeHtml(rawToken) + "</code></p>")
                    + "<p>This link expires in 30 minutes and can be used once. "
                    + "If you did not request a password reset, you can ignore this message.</p>";
            MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                    tenantId, email, "Reset your WorkZenHR password",
                    htmlBody, textBody, MailPort.PASSWORD_RESET));
            if (result == null || !result.isSent()) {
                log.warn("Password reset mail not sent tenant={} to={} status={} detail={}",
                        tenantId, email,
                        result == null ? "NO_RESULT" : result.status(),
                        result == null ? "mail port returned no result" : result.detail());
            }
        } catch (RuntimeException ex) {
            // Delivery problems never fail the request and never leak existence.
            log.warn("Password reset mail delivery failed tenant={} to={} error={}",
                    tenantId, email, ex.getClass().getSimpleName());
        }
    }

    private String tenantResetLink(TenantContext hostTenant, String rawToken) {
        String base = null;
        if (hostTenant != null && hostTenant.host() != null && !hostTenant.host().isBlank()) {
            base = originForHost(hostTenant.host());
        } else if (!resetBaseUrl.isEmpty()) {
            base = stripTrailingSlash(resetBaseUrl);
        } else if (!verificationBaseUrl.isEmpty()) {
            base = stripTrailingSlash(verificationBaseUrl);
        }
        return base == null ? null : resetLink(base, rawToken);
    }

    private String platformResetLink(String rawToken) {
        String base = null;
        if (!resetBaseUrl.isEmpty()) {
            base = stripTrailingSlash(resetBaseUrl);
        } else if (!adminHost.isEmpty()) {
            base = originForHost(adminHost);
        } else if (!verificationBaseUrl.isEmpty()) {
            base = stripTrailingSlash(verificationBaseUrl);
        }
        return base == null ? null : resetLink(base, rawToken);
    }

    private static String resetLink(String base, String rawToken) {
        return base + "/reset-password?token="
                + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
    }

    private static String originForHost(String host) {
        String trimmed = host.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return stripTrailingSlash(trimmed);
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        String scheme = lower.equals("localhost") || lower.startsWith("localhost:")
                || lower.startsWith("127.") || lower.startsWith("[::1]")
                ? "http" : "https";
        return scheme + "://" + trimmed;
    }

    private static String stripTrailingSlash(String value) {
        String base = value.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    // -- audit --------------------------------------------------------------

    private void auditTenant(TenantUser user, String action, String summary, AuthAttemptContext context) {
        if (tenantAuditPort == null) {
            log.info("audit action={} scope=tenant tenantId={} userId={} email={} ip={}",
                    action, user.getTenantId(), user.getId(), user.getEmail(),
                    context == null ? null : context.ip());
            return;
        }
        tenantAuditPort.write(
                user.getTenantId(),
                user.getEmail(),
                user.getRole(),
                action,
                "TENANT_USER",
                user.getId(),
                summary,
                null);
    }

    private void auditPlatform(PlatformUser user, String action, AuthAttemptContext context) {
        // Platform accounts have no tenant; the audit trail is the structured
        // server log (same pattern as platform auth events).
        log.info("audit action={} scope=platform userId={} email={} role={} ip={}",
                action, user.getId(), user.getEmail(), user.getRole(),
                context == null ? null : context.ip());
    }

    // -- helpers ------------------------------------------------------------

    private static boolean isActive(TenantUser user) {
        return user != null && "ACTIVE".equals(user.getStatus());
    }

    private static boolean isActive(PlatformUser user) {
        return user != null && "ACTIVE".equals(user.getStatus());
    }

    private static boolean tokenValid(Instant expiresAt, Instant now) {
        return expiresAt != null && expiresAt.isAfter(now);
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static BusinessException invalidToken() {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, INVALID_TOKEN_MESSAGE);
    }
}
