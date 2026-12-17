package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Issue #32: self-service password reset must not enumerate accounts, must
 * scope tokens to the resolved tenant host, store only token hashes with a
 * short TTL, and on completion rotate the password, clear lockout, revoke
 * every live session and audit the event.
 */
class PasswordResetServiceTest {

    private TenantUserRepository tenantUserRepository;
    private PlatformUserRepository platformUserRepository;
    private PasswordHasher passwordHasher;
    private SessionRepository sessionRepository;
    private SessionTokenFactory sessionTokenFactory;
    private SessionService sessionService;
    private AuthSessionIssuer authSessionIssuer;
    private final List<String> audits = new ArrayList<>();

    @BeforeEach
    void setUp() {
        tenantUserRepository = mock(TenantUserRepository.class);
        platformUserRepository = mock(PlatformUserRepository.class);
        passwordHasher = mock(PasswordHasher.class);
        sessionRepository = mock(SessionRepository.class);
        sessionTokenFactory = mock(SessionTokenFactory.class);
        sessionService = mock(SessionService.class);
        authSessionIssuer = new AuthSessionIssuer(sessionRepository, sessionTokenFactory, sessionService);
        audits.clear();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private TenantAuditPort auditPort() {
        return (tenantId, actorEmail, actorRole, action, entityType, entityId, summary, metadata) ->
                audits.add(action + "|" + tenantId + "|" + actorEmail);
    }

    private PasswordResetService service(MailPort mailPort, String resetBaseUrl, String adminHost) {
        return new PasswordResetService(tenantUserRepository, platformUserRepository, passwordHasher,
                mailPort, resetBaseUrl, "", adminHost, authSessionIssuer, auditPort());
    }

    private static AuthAttemptContext context(String host) {
        return new AuthAttemptContext(host, "203.0.113.9", "JUnit");
    }

    private static void bindTenant(String tenantId, String host) {
        TenantContextHolder.set(new TenantContext(
                tenantId, "workspace", host, ZoneId.of("UTC"), "ACTIVE"));
    }

    private static TenantUser tenantUser(String id, String tenantId, String email) {
        TenantUser user = new TenantUser();
        user.setId(id);
        user.setTenantId(tenantId);
        user.setEmail(email);
        user.setPasswordHash("old-hash");
        user.setRole("EMPLOYEE");
        user.setStatus("ACTIVE");
        user.setMustChangePassword(false);
        return user;
    }

    private static PlatformUser platformUser() {
        PlatformUser user = new PlatformUser();
        user.setId("p1");
        user.setName("Operator");
        user.setEmail("op@workzenhr.test");
        user.setPasswordHash("old-hard");
        user.setRole("OPERATIONS");
        user.setStatus("ACTIVE");
        user.setMustChangePassword(false);
        return user;
    }

    private static String tokenFromMail(MailPort.MailRequest request) {
        String text = request.textBody();
        int index = text.indexOf("token=");
        assertTrue(index >= 0, "expected a reset link in the mail body");
        String tail = text.substring(index + "token=".length());
        String token = tail.split("\\s")[0];
        return URLDecoder.decode(token, StandardCharsets.UTF_8);
    }

    // -- request ------------------------------------------------------------

    @Test
    void forgotPasswordUnknownEmailIsNeutralAndSendsNothing() {
        MailPort mail = mock(MailPort.class);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("ghost@corp.test")).thenReturn(List.of());
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("ghost@corp.test")).thenReturn(Optional.empty());

        ForgotPasswordResponse response = service(mail, "", "").requestReset(
                new ForgotPasswordRequest("ghost@corp.test"), context("unknown.example.com"));

        assertTrue(response.accepted());
        assertEquals(PasswordResetService.GENERIC_RESPONSE_MESSAGE, response.message());
        verify(mail, never()).send(any());
        verify(tenantUserRepository, never()).save(any());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void tenantHostResetStoresHashSendsHostScopedLinkAndAudits() {
        bindTenant("t1", "acme.example.com");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test");
        AtomicReference<MailPort.MailRequest> captured = new AtomicReference<>();
        MailPort mail = request -> {
            captured.set(request);
            return MailPort.MailResult.sent();
        };
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull("t1", "a@corp.test"))
                .thenReturn(Optional.of(user));

        Instant before = Instant.now();
        ForgotPasswordResponse response = service(mail, "", "")
                .requestReset(new ForgotPasswordRequest(" A@Corp.Test "), context("acme.example.com"));

        assertTrue(response.accepted());
        assertEquals(PasswordResetService.GENERIC_RESPONSE_MESSAGE, response.message());
        assertNotNull(captured.get());
        assertEquals("t1", captured.get().tenantId());
        assertEquals("a@corp.test", captured.get().to());
        assertEquals(MailPort.PASSWORD_RESET, captured.get().category());
        String token = tokenFromMail(captured.get());
        assertEquals(EmailVerificationTokens.hash(token), user.getPasswordResetTokenHash(),
                "only the token hash may be stored");
        assertNotNull(user.getPasswordResetExpiresAt());
        assertTrue(user.getPasswordResetExpiresAt().isAfter(before.plus(Duration.ofMinutes(29))));
        assertTrue(user.getPasswordResetExpiresAt().isBefore(before.plus(Duration.ofMinutes(31))));
        assertTrue(captured.get().textBody().contains("https://acme.example.com/reset-password?token="));
        assertTrue(captured.get().htmlBody().contains("https://acme.example.com/reset-password?token="));
        assertTrue(audits.contains("auth.password_reset.requested|t1|a@corp.test"));
        verify(tenantUserRepository, never()).findByEmailAndDeletedAtIsNull(any());
    }

    @Test
    void tenantHostNeverTouchesAnotherTenantsAccount() {
        bindTenant("t1", "acme.example.com");
        MailPort mail = mock(MailPort.class);
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull("t1", "b@other.test"))
                .thenReturn(Optional.empty());

        ForgotPasswordResponse response = service(mail, "", "")
                .requestReset(new ForgotPasswordRequest("b@other.test"), context("acme.example.com"));

        assertTrue(response.accepted());
        verify(tenantUserRepository, never()).findByEmailAndDeletedAtIsNull(any());
        verify(tenantUserRepository, never()).save(any());
        verify(mail, never()).send(any());
        assertTrue(audits.isEmpty());
    }

    @Test
    void unboundHostResetsPlatformAccountWithPlatformLink() {
        AtomicReference<MailPort.MailRequest> captured = new AtomicReference<>();
        MailPort mail = request -> {
            captured.set(request);
            return MailPort.MailResult.sent();
        };
        PlatformUser user = platformUser();
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(user));

        ForgotPasswordResponse response = service(mail, "", "platform.workzenhr.in")
                .requestReset(new ForgotPasswordRequest("op@workzenhr.test"), context("platform.workzenhr.in"));

        assertTrue(response.accepted());
        assertNotNull(captured.get());
        assertNull(captured.get().tenantId());
        assertEquals(MailPort.PASSWORD_RESET, captured.get().category());
        String token = tokenFromMail(captured.get());
        assertEquals(EmailVerificationTokens.hash(token), user.getPasswordResetTokenHash());
        assertTrue(captured.get().textBody().contains("https://platform.workzenhr.in/reset-password?token="));
        verify(platformUserRepository).save(user);
        verify(tenantUserRepository, never()).findByEmailAndDeletedAtIsNull(any());
    }

    @Test
    void unboundHostResetsSingleTenantAccountUsingConfiguredBaseUrl() {
        AtomicReference<MailPort.MailRequest> captured = new AtomicReference<>();
        MailPort mail = request -> {
            captured.set(request);
            return MailPort.MailResult.sent();
        };
        TenantUser user = tenantUser("u1", "t1", "solo@corp.test");
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("solo@corp.test")).thenReturn(Optional.empty());
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("solo@corp.test")).thenReturn(List.of(user));

        service(mail, "https://app.test/", "").requestReset(
                new ForgotPasswordRequest("solo@corp.test"), context("localhost"));

        assertNotNull(captured.get());
        assertTrue(captured.get().textBody().contains("https://app.test/reset-password?token="));
        assertNotNull(user.getPasswordResetTokenHash());
    }

    @Test
    void unboundHostSkipsAmbiguousTenantEmail() {
        MailPort mail = mock(MailPort.class);
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("shared@corp.test")).thenReturn(Optional.empty());
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("shared@corp.test"))
                .thenReturn(List.of(tenantUser("u1", "t1", "shared@corp.test"),
                        tenantUser("u2", "t2", "shared@corp.test")));

        ForgotPasswordResponse response = service(mail, "https://app.test", "").requestReset(
                new ForgotPasswordRequest("shared@corp.test"), context("localhost"));

        assertTrue(response.accepted());
        verify(mail, never()).send(any());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void duplicateRequestsAreThrottledPerEmail() {
        LoginRateLimiter limiter = new LoginRateLimiter(1, Duration.ofMinutes(15), java.time.Clock.systemUTC());
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("ghost@corp.test")).thenReturn(Optional.empty());
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("ghost@corp.test")).thenReturn(List.of());
        PasswordResetService svc = service(mock(MailPort.class), "", "");
        svc.setRateLimiter(limiter);

        svc.requestReset(new ForgotPasswordRequest("ghost@corp.test"), context("localhost"));
        BusinessException throttled = assertThrows(BusinessException.class, () ->
                svc.requestReset(new ForgotPasswordRequest("ghost@corp.test"), context("localhost")));

        assertEquals(429, throttled.status());
        assertEquals("RATE_LIMITED", throttled.errorCode());
    }

    @Test
    void rotatingHostHeaderDoesNotBypassPerEmailThrottle() {
        // Regression: Host is attacker-controlled. Rotating it must not mint a
        // fresh per-email reset budget for the same account.
        LoginRateLimiter limiter = new LoginRateLimiter(1, Duration.ofMinutes(15), java.time.Clock.systemUTC());
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("ghost2@corp.test")).thenReturn(Optional.empty());
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("ghost2@corp.test")).thenReturn(List.of());
        PasswordResetService svc = service(mock(MailPort.class), "", "");
        svc.setRateLimiter(limiter);

        svc.requestReset(new ForgotPasswordRequest("ghost2@corp.test"), context("first.example.com"));
        BusinessException throttled = assertThrows(BusinessException.class, () ->
                svc.requestReset(new ForgotPasswordRequest("ghost2@corp.test"), context("second.example.com")));

        assertEquals(429, throttled.status());
        assertEquals("RATE_LIMITED", throttled.errorCode());
    }

    // -- confirm ------------------------------------------------------------

    @Test
    void tenantResetRotatesPasswordClearsLockoutRevokesAllSessionsAndAudits() {
        bindTenant("t1", "acme.example.com");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test");
        String raw = "raw-reset-token";
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(raw));
        user.setPasswordResetExpiresAt(Instant.now().plus(Duration.ofMinutes(5)));
        user.setMustChangePassword(true);
        user.setFailedLoginCount(4);
        user.setLockedUntil(Instant.now().plusSeconds(300));
        when(tenantUserRepository.findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                "t1", EmailVerificationTokens.hash(raw))).thenReturn(Optional.of(user));
        when(passwordHasher.matches("newPass123", "old-hash")).thenReturn(false);
        when(passwordHasher.hash("newPass123")).thenReturn("new-hash");
        Session live = new Session();
        live.setId("s1");
        live.setUserType("TENANT");
        live.setUserId("u1");
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "u1"))
                .thenReturn(List.of(live));

        ResetPasswordResponse response = service(null, "", "")
                .confirmReset(new ResetPasswordRequest(raw, "newPass123"), context("acme.example.com"));

        assertTrue(response.reset());
        assertEquals("new-hash", user.getPasswordHash());
        assertNull(user.getPasswordResetTokenHash());
        assertNull(user.getPasswordResetExpiresAt());
        assertEquals(Boolean.FALSE, user.getMustChangePassword(), "user chose the new password");
        assertEquals(0, user.getFailedLoginCount());
        assertNull(user.getLockedUntil());
        assertNotNull(live.getRevokedAt(), "every live session must be revoked on reset");
        verify(sessionRepository).save(live);
        verify(tenantUserRepository).save(user);
        assertTrue(audits.contains("auth.password_reset.completed|t1|a@corp.test"));
    }

    @Test
    void resetRejectsExpiredTokenWithoutChangingAnything() {
        bindTenant("t1", "acme.example.com");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test");
        String raw = "expired-token";
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(raw));
        user.setPasswordResetExpiresAt(Instant.now().minusSeconds(1));
        when(tenantUserRepository.findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                "t1", EmailVerificationTokens.hash(raw))).thenReturn(Optional.of(user));

        BusinessException thrown = assertThrows(BusinessException.class, () ->
                service(null, "", "").confirmReset(new ResetPasswordRequest(raw, "newPass123"),
                        context("acme.example.com")));

        assertEquals(400, thrown.status());
        assertEquals(PasswordResetService.INVALID_TOKEN_MESSAGE, thrown.getMessage());
        assertEquals("old-hash", user.getPasswordHash());
        verify(tenantUserRepository, never()).save(any());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void resetOnAnotherTenantHostCannotRedeemTheToken() {
        bindTenant("t2", "other.example.com");
        String raw = "tenant-a-token";
        when(tenantUserRepository.findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                "t2", EmailVerificationTokens.hash(raw))).thenReturn(Optional.empty());

        BusinessException thrown = assertThrows(BusinessException.class, () ->
                service(null, "", "").confirmReset(new ResetPasswordRequest(raw, "newPass123"),
                        context("other.example.com")));

        assertEquals(400, thrown.status());
        assertEquals(PasswordResetService.INVALID_TOKEN_MESSAGE, thrown.getMessage());
        verify(tenantUserRepository, never()).findByPasswordResetTokenHashAndDeletedAtIsNull(any());
    }

    @Test
    void resetEnforcesPasswordStrengthBeforePersisting() {
        bindTenant("t1", "acme.example.com");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test");
        String raw = "weak-token";
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(raw));
        user.setPasswordResetExpiresAt(Instant.now().plus(Duration.ofMinutes(5)));
        when(tenantUserRepository.findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                "t1", EmailVerificationTokens.hash(raw))).thenReturn(Optional.of(user));

        BusinessException thrown = assertThrows(BusinessException.class, () ->
                service(null, "", "").confirmReset(new ResetPasswordRequest(raw, "short"),
                        context("acme.example.com")));

        assertEquals(422, thrown.status());
        assertEquals("VALIDATION_FAILED", thrown.errorCode());
        assertNotNull(user.getPasswordResetTokenHash(), "token stays usable after a weak-password retry");
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void resetRejectsNewPasswordEqualToCurrent() {
        bindTenant("t1", "acme.example.com");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test");
        String raw = "same-token";
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(raw));
        user.setPasswordResetExpiresAt(Instant.now().plus(Duration.ofMinutes(5)));
        when(tenantUserRepository.findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                "t1", EmailVerificationTokens.hash(raw))).thenReturn(Optional.of(user));
        when(passwordHasher.matches("samePass123", "old-hash")).thenReturn(true);

        BusinessException thrown = assertThrows(BusinessException.class, () ->
                service(null, "", "").confirmReset(new ResetPasswordRequest(raw, "samePass123"),
                        context("acme.example.com")));

        assertEquals(422, thrown.status());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void platformResetRotatesPasswordAndRevokesPlatformSessions() {
        PlatformUser user = platformUser();
        String raw = "platform-token";
        user.setPasswordResetTokenHash(EmailVerificationTokens.hash(raw));
        user.setPasswordResetExpiresAt(Instant.now().plus(Duration.ofMinutes(5)));
        when(platformUserRepository.findByPasswordResetTokenHashAndDeletedAtIsNull(
                EmailVerificationTokens.hash(raw))).thenReturn(Optional.of(user));
        when(passwordHasher.matches("newPass123", "old-hard")).thenReturn(false);
        when(passwordHasher.hash("newPass123")).thenReturn("new-platform-hash");
        Session live = new Session();
        live.setId("s2");
        live.setUserType("PLATFORM");
        live.setUserId("p1");
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("PLATFORM", "p1"))
                .thenReturn(List.of(live));

        ResetPasswordResponse response = service(null, "", "platform.workzenhr.in")
                .confirmReset(new ResetPasswordRequest(raw, "newPass123"), context("platform.workzenhr.in"));

        assertTrue(response.reset());
        assertEquals("new-platform-hash", user.getPasswordHash());
        assertNull(user.getPasswordResetTokenHash());
        assertNotNull(live.getRevokedAt());
        verify(platformUserRepository).save(user);
        assertTrue(audits.isEmpty(), "platform audit is log-only, never a tenant audit row");
    }

    @Test
    void unknownTokenIsRejectedWithGenericInvalidLinkError() {
        bindTenant("t1", "acme.example.com");
        when(tenantUserRepository.findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
                "t1", EmailVerificationTokens.hash("bogus"))).thenReturn(Optional.empty());

        BusinessException thrown = assertThrows(BusinessException.class, () ->
                service(null, "", "").confirmReset(new ResetPasswordRequest("bogus", "newPass123"),
                        context("acme.example.com")));
        assertEquals(400, thrown.status());
        assertEquals(PasswordResetService.INVALID_TOKEN_MESSAGE, thrown.getMessage());
        assertInstanceOf(BusinessException.class, thrown);
    }

    @Test
    void disabledAccountCannotResetPassword() {
        bindTenant("t1", "acme.example.com");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test");
        user.setStatus("DISABLED");
        MailPort mail = mock(MailPort.class);
        when(tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull("t1", "a@corp.test"))
                .thenReturn(Optional.of(user));

        service(mail, "", "").requestReset(new ForgotPasswordRequest("a@corp.test"),
                context("acme.example.com"));

        verify(mail, never()).send(any());
        verify(tenantUserRepository, never()).save(any());
        assertNull(user.getPasswordResetTokenHash());
    }
}
