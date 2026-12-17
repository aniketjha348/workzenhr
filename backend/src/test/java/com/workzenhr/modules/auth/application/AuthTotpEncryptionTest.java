package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * TOTP secrets are encrypted at rest when a key is configured: enrolment
 * stores ciphertext, confirm/login decrypt transparently, and an enrolled
 * account whose secret is missing or undecryptable fails closed instead of
 * skipping MFA.
 */
class AuthTotpEncryptionTest {

    private static final String KEY_B64 = Base64.getEncoder().encodeToString(filled(32, 9));
    private static final String OTHER_KEY_B64 = Base64.getEncoder().encodeToString(filled(32, 4));

    private static byte[] filled(int length, int value) {
        byte[] bytes = new byte[length];
        java.util.Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    private TenantUserRepository tenantUserRepository;
    private PlatformUserRepository platformUserRepository;
    private TenantRoleRepository tenantRoleRepository;
    private SessionRepository sessionRepository;
    private PasswordHasher passwordHasher;
    private SessionTokenFactory sessionTokenFactory;
    private CurrentUserProvider currentUserProvider;
    private SessionService sessionService;
    private TotpService totp;

    @BeforeEach
    void setUp() {
        IssuedTokenHolder.clear();
        tenantUserRepository = mock(TenantUserRepository.class);
        platformUserRepository = mock(PlatformUserRepository.class);
        tenantRoleRepository = mock(TenantRoleRepository.class);
        sessionRepository = mock(SessionRepository.class);
        passwordHasher = mock(PasswordHasher.class);
        sessionTokenFactory = mock(SessionTokenFactory.class);
        currentUserProvider = mock(CurrentUserProvider.class);
        sessionService = mock(SessionService.class);
        totp = new TotpService();
        when(sessionTokenFactory.newToken()).thenReturn("raw-token");
        when(sessionTokenFactory.hashToken("raw-token")).thenReturn("stored-hash");
        when(sessionTokenFactory.timeToLive()).thenReturn(Duration.ofDays(30));
    }

    @AfterEach
    void tearDown() {
        IssuedTokenHolder.clear();
        com.workzenhr.platform.tenant.TenantContextHolder.clear();
    }

    private AuthServiceImpl auth(String totpKey) {
        return new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, sessionTokenFactory,
                currentUserProvider, sessionService, totp, null, null, "", null, totpKey);
    }

    private static TenantUser user(String id, String tenantId, String email) {
        TenantUser user = new TenantUser();
        user.setId(id);
        user.setTenantId(tenantId);
        user.setEmail(email);
        user.setPasswordHash("stored-hash-1");
        user.setRole("EMPLOYEE");
        user.setStatus("ACTIVE");
        user.setMustChangePassword(false);
        return user;
    }

    private static AuthAttemptContext context(String host) {
        return new AuthAttemptContext(host, "203.0.113.7", "JUnit");
    }

    @Test
    void enrolmentStoresCiphertextAndConfirmStillWorks() {
        TenantUser user = user("u1", "t1", "a@corp.test");
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(
                new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null,
                        false, List.of(), SessionScope.TENANT)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));

        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);
        AuthServiceImpl svc = auth(KEY_B64);
        String rawSecret = svc.mfaSetup(new MfaSetupRequest("secret123")).secret();

        assertTrue(user.getTotpSecret().startsWith(TotpSecretCipher.ENC_PREFIX),
                "stored secret must be encrypted at rest");
        assertNotEquals(rawSecret, user.getTotpSecret());
        assertEquals(Boolean.FALSE, user.getTotpEnabled());

        String code = totp.currentCode(rawSecret, Instant.now());
        assertTrue(svc.mfaConfirm(new MfaConfirmRequest(code)).enabled());
        assertEquals(Boolean.TRUE, user.getTotpEnabled());
    }

    @Test
    void loginDecryptsStoredSecretAndVerifiesCode() {
        TotpSecretCipher cipher = new TotpSecretCipher(KEY_B64);
        TenantUser user = user("u1", "t1", "a@corp.test");
        String rawSecret = totp.generateSecret();
        user.setTotpEnabled(true);
        user.setTotpSecret(cipher.encrypt(rawSecret));
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        AuthServiceImpl svc = auth(KEY_B64);
        String code = totp.currentCode(rawSecret, Instant.now());
        TenantSessionResponse response = svc.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123", code), context("corp.example.com"));

        assertEquals("tenant", response.userType());
        verify(sessionRepository).save(any());
    }

    @Test
    void undecryptableOrMissingSecretFailsClosedInsteadOfSkippingMfa() {
        TotpSecretCipher otherCipher = new TotpSecretCipher(OTHER_KEY_B64);
        String rawSecret = totp.generateSecret();
        TenantUser user = user("u1", "t1", "a@corp.test");
        user.setTotpEnabled(true);
        user.setTotpSecret(otherCipher.encrypt(rawSecret));
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        AuthServiceImpl svc = auth(KEY_B64);
        String code = totp.currentCode(rawSecret, Instant.now());
        BusinessException wrongKey = assertThrows(BusinessException.class,
                () -> svc.loginTenant(new TenantLoginRequest("a@corp.test", "secret123", code),
                        context("corp.example.com")));
        assertEquals("MFA_UNAVAILABLE", wrongKey.errorCode());
        assertEquals(503, wrongKey.status());
        verify(sessionRepository, never()).save(any());

        // Enabled flag with a null secret must also refuse (old code skipped MFA).
        user.setTotpSecret(null);
        BusinessException missingSecret = assertThrows(BusinessException.class,
                () -> svc.loginTenant(new TenantLoginRequest("a@corp.test", "secret123", code),
                        context("corp.example.com")));
        assertEquals("MFA_UNAVAILABLE", missingSecret.errorCode());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void platformLoginUsesTheSameEncryptedSecretPath() {
        TotpSecretCipher cipher = new TotpSecretCipher(KEY_B64);
        String rawSecret = totp.generateSecret();
        com.workzenhr.modules.auth.domain.PlatformUser operator =
                new com.workzenhr.modules.auth.domain.PlatformUser();
        operator.setId("p1");
        operator.setName("Operator");
        operator.setEmail("op@workzenhr.test");
        operator.setPasswordHash("stored-hash-op");
        operator.setRole("OPERATIONS");
        operator.setStatus("ACTIVE");
        operator.setMustChangePassword(false);
        operator.setTotpEnabled(true);
        operator.setTotpSecret(cipher.encrypt(rawSecret));
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(operator));
        when(passwordHasher.matches("op-secret", "stored-hash-op")).thenReturn(true);

        AuthServiceImpl svc = auth(KEY_B64);
        String code = totp.currentCode(rawSecret, Instant.now());
        PlatformSessionResponse response = svc.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "op-secret", code),
                context("platform.example.com"));

        assertEquals("platform", response.userType());
        verify(sessionRepository).save(any());
    }
}
