package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.TenantProvisioningPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.time.Duration;
import java.time.ZoneId;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AuthServiceImplTest {

    private TenantUserRepository tenantUserRepository;
    private PlatformUserRepository platformUserRepository;
    private TenantRoleRepository tenantRoleRepository;
    private SessionRepository sessionRepository;
    private PasswordHasher passwordHasher;
    private SessionTokenFactory sessionTokenFactory;
    private CurrentUserProvider currentUserProvider;
    private SessionService sessionService;
    private AuthServiceImpl service;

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
        service = new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher,
                sessionTokenFactory, currentUserProvider, sessionService);
        when(sessionTokenFactory.newToken()).thenReturn("raw-token");
        when(sessionTokenFactory.hashToken("raw-token")).thenReturn("stored-hash");
        when(sessionTokenFactory.timeToLive()).thenReturn(Duration.ofDays(30));
    }

    @AfterEach
    void clearIssuedTokenHolder() {
        IssuedTokenHolder.clear();
        TenantContextHolder.clear();
    }

    private static void bindTenant(String tenantId) {
        TenantContextHolder.set(new TenantContext(
                tenantId, "workspace", "workspace.example.com", ZoneId.of("UTC"), "ACTIVE"));
    }

    private static AuthAttemptContext context(String host) {
        return new AuthAttemptContext(host, "203.0.113.7", "JUnit-Agent");
    }

    private static TenantUser tenantUser(String id, String tenantId, String email,
                                         String hash, String status, boolean mustChange) {
        TenantUser user = new TenantUser();
        user.setId(id);
        user.setTenantId(tenantId);
        user.setEmail(email);
        user.setPasswordHash(hash);
        user.setRole("EMPLOYEE");
        user.setStatus(status);
        user.setMustChangePassword(mustChange);
        return user;
    }

    private static PlatformUser platformUser(String hash, String status) {
        PlatformUser user = new PlatformUser();
        user.setId("p1");
        user.setName("Operator");
        user.setEmail("op@workzenhr.test");
        user.setPasswordHash(hash);
        user.setRole("OPERATIONS");
        user.setStatus(status);
        user.setMustChangePassword(false);
        return user;
    }

    // -- tenant login ------------------------------------------------------

    @Test
    void tenantLoginSuccessCreatesSessionWithHashedTokenAndPreservesMustChange() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", true);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        TenantSessionResponse response = service.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123"), context("corp.example.com"));

        assertEquals("tenant", response.userType());
        assertEquals("u1", response.user().id());
        assertEquals("a", response.user().name());
        assertTrue(response.user().mustChangePassword(), "mustChangePassword must be preserved");
        assertTrue(response.permissions().contains("ess:access"));
        assertNotNull(user.getLastLoginAt());
        assertTrue(user.getLastLoginAt().isBefore(LocalDateTime.now().plusMinutes(1)));

        ArgumentCaptor<Session> captor = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).save(captor.capture());
        Session saved = captor.getValue();
        assertEquals("TENANT", saved.getUserType());
        assertEquals("u1", saved.getUserId());
        assertEquals("t1", saved.getTenantId());
        assertEquals("stored-hash", saved.getTokenHash(), "only the token hash may be stored");
        assertEquals(Optional.of("raw-token"), IssuedTokenHolder.consume(),
                "raw token must be handed once to the controller for the cookie (never stored/returned)");
        assertNotNull(saved.getExpiresAt());
        assertTrue(saved.getExpiresAt().isAfter(LocalDateTime.now().plusDays(29)));
        assertTrue(saved.getExpiresAt().isBefore(LocalDateTime.now().plusDays(31)));
        assertNull(saved.getRevokedAt());
    }

    @Test
    void tenantLoginWrongPasswordThrowsAndCreatesNoSession() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("wrong-pass", "stored-hash-1")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("a@corp.test", "wrong-pass"), context("corp.example.com")));
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void tenantLoginUnknownUserDummiesThenThrows() {
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("ghost@corp.test")).thenReturn(List.of());

        assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("ghost@corp.test", "whatever1"), context("corp.example.com")));
        verify(passwordHasher).verifyAgainstDummy("whatever1");
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void tenantLoginInactiveAccountThrowsAfterPasswordCheck() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "DISABLED", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        BusinessException thrown = assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123"), context("corp.example.com")));
        assertEquals(403, thrown.status());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void tenantLoginSameEmailInTwoTenantsDisambiguatedByPassword() {
        TenantUser first = tenantUser("u1", "t1", "shared@corp.test", "hash-t1", "ACTIVE", false);
        TenantUser second = tenantUser("u2", "t2", "shared@corp.test", "hash-t2", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("shared@corp.test"))
                .thenReturn(List.of(first, second));
        when(passwordHasher.matches("secret123", "hash-t1")).thenReturn(false);
        when(passwordHasher.matches("secret123", "hash-t2")).thenReturn(true);

        TenantSessionResponse response = service.loginTenant(
                new TenantLoginRequest("shared@corp.test", "secret123"), context("unknown.example.com"));

        assertEquals("u2", response.user().id());
        assertEquals("t2", response.tenant().id());
    }

    @Test
    void tenantLoginAmbiguousPasswordMatchesFailClosed() {
        TenantUser first = tenantUser("u1", "t1", "shared@corp.test", "hash-t1", "ACTIVE", false);
        TenantUser second = tenantUser("u2", "t2", "shared@corp.test", "hash-t2", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("shared@corp.test"))
                .thenReturn(List.of(first, second));
        when(passwordHasher.matches("secret123", "hash-t1")).thenReturn(true);
        when(passwordHasher.matches("secret123", "hash-t2")).thenReturn(true);

        assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("shared@corp.test", "secret123"), context("localhost")));
        verify(sessionRepository, never()).save(any());
    }

    // -- platform login ----------------------------------------------------

    @Test
    void platformLoginSuccessCreatesPlatformSession() {
        PlatformUser user = platformUser("stored-hash-p", "ACTIVE");
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-p")).thenReturn(true);

        PlatformSessionResponse response = service.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "secret123"), context("admin.example.com"));

        assertEquals("platform", response.userType());
        assertEquals("p1", response.user().id());
        assertEquals("OPERATIONS", response.user().role());
        assertNotNull(user.getLastLoginAt());

        ArgumentCaptor<Session> captor = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).save(captor.capture());
        assertEquals("PLATFORM", captor.getValue().getUserType());
        assertNull(captor.getValue().getTenantId());
        assertEquals("stored-hash", captor.getValue().getTokenHash());
    }

    @Test
    void platformLoginWrongPasswordAndUnknownUserThrow() {
        PlatformUser user = platformUser("stored-hash-p", "ACTIVE");
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("bad", "stored-hash-p")).thenReturn(false);
        assertThrows(BusinessException.class, () -> service.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "bad"), context("admin.example.com")));

        when(platformUserRepository.findByEmailAndDeletedAtIsNull("ghost@workzenhr.test"))
                .thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.loginPlatform(
                new PlatformLoginRequest("ghost@workzenhr.test", "bad"), context("admin.example.com")));
        verify(passwordHasher).verifyAgainstDummy("bad");
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void platformLoginWithMfaRequiresACodeAndThenAcceptsIt() {
        TotpService totp = mock(TotpService.class);
        AuthServiceImpl svc = new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher,
                sessionTokenFactory, currentUserProvider, sessionService, totp);
        PlatformUser user = platformUser("stored-hash-p", "ACTIVE");
        user.setTotpEnabled(true);
        user.setTotpSecret("SECRET");
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-p")).thenReturn(true);

        // No code: distinct MFA_REQUIRED so the console can reveal the field.
        BusinessException required = assertThrows(BusinessException.class, () -> svc.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "secret123"), context("admin.example.com")));
        assertEquals(401, required.status());
        assertEquals("MFA_REQUIRED", required.errorCode());
        verify(sessionRepository, never()).save(any());

        // Correct code: session minted, replay step persisted.
        when(totp.verifyStep(eq("SECRET"), eq("123456"), any())).thenReturn(4242L);
        PlatformSessionResponse response = svc.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "secret123", "123456"),
                context("admin.example.com"));
        assertEquals("platform", response.userType());
        assertEquals(4242L, user.getTotpLastStep());
        verify(sessionRepository).save(any());
    }

    @Test
    void platformLoginWithWrongMfaCodeCountsTowardLockout() {
        TotpService totp = mock(TotpService.class);
        AuthServiceImpl svc = new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher,
                sessionTokenFactory, currentUserProvider, sessionService, totp);
        PlatformUser user = platformUser("stored-hash-p", "ACTIVE");
        user.setTotpEnabled(true);
        user.setTotpSecret("SECRET");
        user.setFailedLoginCount(0);
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-p")).thenReturn(true);
        when(totp.verifyStep(eq("SECRET"), eq("000000"), any())).thenReturn(-1L);

        assertThrows(BusinessException.class, () -> svc.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "secret123", "000000"),
                context("admin.example.com")));
        assertEquals(1, user.getFailedLoginCount());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void platformLoginInactiveThrows403() {
        PlatformUser user = platformUser("stored-hash-p", "DISABLED");
        when(platformUserRepository.findByEmailAndDeletedAtIsNull("op@workzenhr.test"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-p")).thenReturn(true);

        BusinessException thrown = assertThrows(BusinessException.class, () -> service.loginPlatform(
                new PlatformLoginRequest("op@workzenhr.test", "secret123"), context("admin.example.com")));
        assertEquals(403, thrown.status());
        verify(sessionRepository, never()).save(any());
    }

    // -- change password ---------------------------------------------------

    private CurrentUser tenantCurrent(boolean mustChange) {
        return new CurrentUser("u1", "t1", "a@corp.test", "a", "EMPLOYEE", "ACTIVE",
                null, mustChange, List.of("ess:access"), SessionScope.TENANT);
    }

    @Test
    void changePasswordSuccessHashesAndRevokesOtherSessionsOnly() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "old-hash", "ACTIVE", true);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(tenantCurrent(true)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("oldPass123", "old-hash")).thenReturn(true);
        when(passwordHasher.matches("newPass456", "old-hash")).thenReturn(false);
        when(passwordHasher.hash("newPass456")).thenReturn("new-hash");
        when(sessionService.currentSessionId(SessionScope.TENANT)).thenReturn(Optional.of("sess-keep"));

        Session keep = new Session();
        keep.setId("sess-keep");
        Session other = new Session();
        other.setId("sess-other");
        when(sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull("TENANT", "u1"))
                .thenReturn(List.of(keep, other));

        ChangePasswordResponse response = service.changePassword(
                new ChangePasswordRequest("oldPass123", "newPass456"));

        assertTrue(response.changed());
        assertEquals("tenant", response.userType());
        assertEquals("new-hash", user.getPasswordHash());
        assertEquals(Boolean.FALSE, user.getMustChangePassword());
        assertNull(keep.getRevokedAt(), "current session must survive password change");
        assertNotNull(other.getRevokedAt());
        assertTrue(IssuedTokenHolder.consume().isEmpty(),
                "changePassword mints no new token, so the controller must set no cookie");
    }

    @Test
    void changePasswordWrongCurrentThrowsAndSavesNothing() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "old-hash", "ACTIVE", false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(tenantCurrent(false)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("bad-current", "old-hash")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.changePassword(
                new ChangePasswordRequest("bad-current", "newPass456")));
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void changePasswordWeakNewPasswordThrows() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "old-hash", "ACTIVE", false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(tenantCurrent(false)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("oldPass123", "old-hash")).thenReturn(true);

        BusinessException thrown = assertThrows(BusinessException.class, () -> service.changePassword(
                new ChangePasswordRequest("oldPass123", "short")));
        assertTrue(thrown.getMessage().contains("at least 8"));
    }

    @Test
    void changePasswordUnauthenticatedThrows() {
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.empty());

        BusinessException thrown = assertThrows(BusinessException.class, () -> service.changePassword(
                new ChangePasswordRequest("oldPass123", "newPass456")));
        assertEquals(401, thrown.status());
    }

    @Test
    void slugCheckNeverClaimsAvailabilityWhenUnavailable() {
        SlugCheckResponse response = service.checkSlugAvailability(new SlugCheckRequest("acme"));
        assertEquals(false, response.available());
        assertNotNull(response.error());
    }


    // -- self-serve signup -------------------------------------------------

    private AuthServiceImpl serviceWithProvisioning(TenantProvisioningPort port) {
        return new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher,
                sessionTokenFactory, currentUserProvider, sessionService, port);
    }

    private AuthServiceImpl serviceWithProvisioningAndMailPort(
            TenantProvisioningPort port, MailPort mailPort, String verificationBaseUrl) {
        return new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, sessionTokenFactory,
                currentUserProvider, sessionService, new TotpService(), null, mailPort,
                verificationBaseUrl, port);
    }

    @Test
    void signupProvisionsWorkspaceAndMintsOwnerSession() {
        TenantProvisioningPort port = mock(TenantProvisioningPort.class);
        when(passwordHasher.hash("secret123")).thenReturn("bcrypt-hash");
        when(port.provisionWorkspace(any())).thenReturn(
                new TenantProvisioningPort.ProvisionedOwner(
                        "t-new", "u-owner", "acme", "Acme Pvt Ltd",
                        "owner@acme.test", "OWNER", "ACTIVE", "emp-owner"));

        TenantSessionResponse response = serviceWithProvisioning(port).signup(
                new SignupRequest("Acme Pvt Ltd", "acme", "Asha", "owner@acme.test",
                        "secret123", "growth", "IT", "11-50"),
                context("acme.example.com"));

        assertEquals("tenant", response.userType());
        assertEquals("u-owner", response.user().id());
        assertEquals("OWNER", response.user().role());
        assertEquals("emp-owner", response.user().employeeId());
        assertTrue(response.permissions().contains("*"));

        ArgumentCaptor<TenantProvisioningPort.ProvisionRequest> captor =
                ArgumentCaptor.forClass(TenantProvisioningPort.ProvisionRequest.class);
        verify(port).provisionWorkspace(captor.capture());
        assertEquals("acme", captor.getValue().slug());
        assertEquals("owner@acme.test", captor.getValue().ownerEmail());
        assertEquals("bcrypt-hash", captor.getValue().ownerPasswordHash(),
                "the port must never receive a plaintext password");
        assertEquals("growth", captor.getValue().planKey());

        ArgumentCaptor<Session> session = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).save(session.capture());
        assertEquals("TENANT", session.getValue().getUserType());
        assertEquals("t-new", session.getValue().getTenantId());
        assertEquals("u-owner", session.getValue().getUserId());
        assertEquals(Optional.of("raw-token"), IssuedTokenHolder.consume());
    }

    @Test
    void signupSendsVerificationEmailAndReturnsUnverifiedOwnerSession() {
        TenantProvisioningPort port = mock(TenantProvisioningPort.class);
        when(passwordHasher.hash("secret123")).thenReturn("bcrypt-hash");
        when(port.provisionWorkspace(any())).thenReturn(
                new TenantProvisioningPort.ProvisionedOwner(
                        "t-new", "u-owner", "acme", "Acme Pvt Ltd",
                        "owner@acme.test", "OWNER", "ACTIVE", "emp-owner"));
        TenantUser owner = tenantUser("u-owner", "t-new", "owner@acme.test",
                "bcrypt-hash", "ACTIVE", false);
        owner.setEmailVerified(false);
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u-owner", "t-new"))
                .thenReturn(Optional.of(owner));
        java.util.concurrent.atomic.AtomicReference<MailPort.MailRequest> sent =
                new java.util.concurrent.atomic.AtomicReference<>();
        MailPort mail = request -> {
            sent.set(request);
            return MailPort.MailResult.sent();
        };

        TenantSessionResponse response = serviceWithProvisioningAndMailPort(
                port, mail, "https://workzenhr.in").signup(
                new SignupRequest("Acme Pvt Ltd", "acme", "Asha", "owner@acme.test",
                        "secret123", "growth", "IT", "11-50"),
                context("acme.example.com"));

        assertFalse(response.user().emailVerified());
        assertNotNull(sent.get());
        assertEquals(MailPort.EMAIL_VERIFICATION, sent.get().category());
        assertTrue(sent.get().textBody().contains("https://workzenhr.in/verify-email?token="));
        assertNotNull(owner.getEmailVerificationTokenHash());
    }

    @Test
    void signupRejectsWeakPasswordBeforeProvisioning() {
        TenantProvisioningPort port = mock(TenantProvisioningPort.class);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> serviceWithProvisioning(port).signup(
                        new SignupRequest("Acme", "acme", "Asha", "owner@acme.test",
                                "short", "growth", null, null),
                        context("acme.example.com")));

        assertEquals(422, failure.status());
        verify(port, never()).provisionWorkspace(any());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void signupWithoutProvisioningPortFailsHonestly() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.signup(
                        new SignupRequest("Acme", "acme", "Asha", "owner@acme.test",
                                "secret123", "growth", null, null),
                        context("acme.example.com")));
        assertEquals(503, failure.status());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void tenantLoginLocksAfterThresholdFailures() {
        bindTenant("t1");
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setFailedLoginCount(4);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("wrong-pass", "stored-hash-1")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("a@corp.test", "wrong-pass"), context("corp.example.com")));
        assertEquals(5, user.getFailedLoginCount());
        assertNotNull(user.getLockedUntil());
        assertTrue(user.getLockedUntil().isAfter(java.time.Instant.now()));
    }

    @Test
    void tenantLoginWhileLockedFails403WithoutPasswordCheck() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setFailedLoginCount(5);
        user.setLockedUntil(java.time.Instant.now().plusSeconds(600));
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123"), context("corp.example.com")));
        assertEquals(403, ex.status());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void tenantLoginSuccessResetsFailureCounter() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setFailedLoginCount(3);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        service.loginTenant(new TenantLoginRequest("a@corp.test", "secret123"), context("corp.example.com"));
        assertEquals(0, user.getFailedLoginCount());
        assertNull(user.getLockedUntil());
    }

    @Test
    void suspendedWorkspaceCannotMintASession() {
        TenantContextHolder.set(new TenantContext(
                "t1", "workspace", "workspace.example.com", ZoneId.of("UTC"), "SUSPENDED"));
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123"), context("workspace.example.com")));

        assertEquals(403, ex.status());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void failedLoginOnOneTenantHostNeverTouchesAnotherTenantsCounter() {
        // Same email in two workspaces. The request is bound to t2's host, so
        // t1's row (one failure away from lockout) must stay untouched.
        bindTenant("t2");
        TenantUser victim = tenantUser("u1", "t1", "shared@corp.test", "hash-t1", "ACTIVE", false);
        victim.setFailedLoginCount(4);
        TenantUser target = tenantUser("u2", "t2", "shared@corp.test", "hash-t2", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("shared@corp.test"))
                .thenReturn(List.of(victim, target));
        when(passwordHasher.matches("wrong-pass", "hash-t2")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("shared@corp.test", "wrong-pass"), context("workspace.example.com")));

        assertEquals(4, victim.getFailedLoginCount(), "foreign tenant counter must not move");
        assertNull(victim.getLockedUntil(), "foreign tenant must not be locked out");
        assertEquals(1, target.getFailedLoginCount());
        verify(tenantUserRepository, never()).save(victim);
    }

    @Test
    void loginOnTenantHostForEmailOwnedElsewhereFailsWithoutLockoutSideEffects() {
        bindTenant("t2");
        TenantUser victim = tenantUser("u1", "t1", "victim@corp.test", "hash-t1", "ACTIVE", false);
        victim.setFailedLoginCount(4);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("victim@corp.test"))
                .thenReturn(List.of(victim));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("victim@corp.test", "anything1"), context("workspace.example.com")));

        assertEquals(401, ex.status());
        assertEquals(4, victim.getFailedLoginCount(), "no counter may be incremented for a foreign-tenant email");
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void unboundHostLoginDoesNotIncrementWhenEmailIsAmbiguous() {
        TenantUser first = tenantUser("u1", "t1", "shared@corp.test", "hash-t1", "ACTIVE", false);
        TenantUser second = tenantUser("u2", "t2", "shared@corp.test", "hash-t2", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("shared@corp.test"))
                .thenReturn(List.of(first, second));
        when(passwordHasher.matches("wrong-pass", "hash-t1")).thenReturn(false);
        when(passwordHasher.matches("wrong-pass", "hash-t2")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.loginTenant(
                new TenantLoginRequest("shared@corp.test", "wrong-pass"), context("localhost")));

        assertNull(first.getLockedUntil());
        assertNull(second.getLockedUntil());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void tenantLoginWithTotpEnrolledRequiresValidCode() {
        TotpService totp = new TotpService();
        String secret = totp.generateSecret();
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setTotpEnabled(true);
        user.setTotpSecret(secret);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);
        AuthServiceImpl totpService = new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, sessionTokenFactory,
                currentUserProvider, sessionService, totp);

        // Missing code -> rejected, no session.
        assertThrows(BusinessException.class, () -> totpService.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123"), context("corp.example.com")));
        verify(sessionRepository, never()).save(any());

        // Valid code -> session created and its time step consumed.
        String code = totp.currentCode(secret, java.time.Instant.now());
        assertNotNull(totpService.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123", code), context("corp.example.com")));
        assertNotNull(user.getTotpLastStep());

        // Replaying the same code inside its window must not mint another session.
        assertThrows(BusinessException.class, () -> totpService.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123", code), context("corp.example.com")));
    }

    @Test
    void tenantLoginWithEmailOtpEnabledChallengesThenMintsAfterVerification() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test")).thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);
        AuthServiceImpl svc = new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, sessionTokenFactory,
                currentUserProvider, sessionService, new TotpService());
        LoginEmailOtpService emailOtp = mock(LoginEmailOtpService.class);
        when(emailOtp.required(user)).thenReturn(true);
        svc.setLoginEmailOtpService(emailOtp);

        // No code yet: one is issued and no session is minted.
        BusinessException ex = assertThrows(BusinessException.class, () -> svc.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123"), context("corp.example.com")));
        assertEquals("EMAIL_OTP_REQUIRED", ex.errorCode());
        assertEquals(401, ex.status());
        verify(emailOtp).issue(user);
        verify(sessionRepository, never()).save(any());

        // Correct code: verified, then the session is minted.
        assertNotNull(svc.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123", null, "123456"),
                context("corp.example.com")));
        verify(emailOtp).verify(user, "123456");
    }

    @Test
    void mfaConfirmationConsumesTheCodeSoLoginCannotReplayIt() {
        TotpService totp = new TotpService();
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(
                new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null,
                        false, List.of(), SessionScope.TENANT)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));
        when(tenantUserRepository.findByEmailAndDeletedAtIsNull("a@corp.test"))
                .thenReturn(List.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);
        AuthServiceImpl svc = new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, sessionTokenFactory,
                currentUserProvider, sessionService, totp);

        String secret = svc.mfaSetup(new MfaSetupRequest("secret123")).secret();
        String code = totp.currentCode(secret, java.time.Instant.now());
        assertTrue(svc.mfaConfirm(new MfaConfirmRequest(code)).enabled());
        assertNotNull(user.getTotpLastStep());

        // That enrolment code is spent: it cannot also be used to sign in.
        assertThrows(BusinessException.class, () -> svc.loginTenant(
                new TenantLoginRequest("a@corp.test", "secret123", code), context("corp.example.com")));
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void mfaDisableClearsTheReplayWindow() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setTotpEnabled(true);
        user.setTotpSecret("JBSWY3DPEHPK3PXP");
        user.setTotpLastStep(1234567L);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(
                new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null,
                        false, List.of(), SessionScope.TENANT)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(user));
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        service.mfaDisable(new MfaDisableRequest("secret123"));

        assertNull(user.getTotpLastStep());
    }

    @Test
    void verifyEmailConfirmsAndClearsToken() {
        String raw = "test-token-123";
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setEmailVerified(false);
        user.setEmailVerificationTokenHash(EmailVerificationTokens.hash(raw));
        user.setEmailVerificationExpiresAt(java.time.Instant.now().plusSeconds(3600));
        when(tenantUserRepository.findByEmailVerificationTokenHashAndDeletedAtIsNull(EmailVerificationTokens.hash(raw)))
                .thenReturn(Optional.of(user));

        EmailVerificationResponse response = service.verifyEmail(new VerifyEmailRequest(raw));
        assertTrue(response.verified());
        assertEquals("a@corp.test", response.email());
        assertNull(response.token());
        assertEquals(Boolean.TRUE, user.getEmailVerified());
        assertNull(user.getEmailVerificationTokenHash());
    }

    @Test
    void verifyEmailExpiredTokenRejected() {
        String raw = "test-token-456";
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setEmailVerificationTokenHash(EmailVerificationTokens.hash(raw));
        user.setEmailVerificationExpiresAt(java.time.Instant.now().minusSeconds(3600));
        when(tenantUserRepository.findByEmailVerificationTokenHashAndDeletedAtIsNull(EmailVerificationTokens.hash(raw)))
                .thenReturn(Optional.of(user));

        assertThrows(BusinessException.class, () -> service.verifyEmail(new VerifyEmailRequest(raw)));
        assertTrue(!Boolean.TRUE.equals(user.getEmailVerified()));
    }

    @Test
    void resendVerificationNeverReturnsRawToken() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setEmailVerified(false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(
                new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null, false, List.of(), SessionScope.TENANT)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1")).thenReturn(Optional.of(user));

        EmailVerificationResponse response = service.resendVerification();
        assertNull(response.token());
        assertFalse(response.emailSent());
        assertNotNull(user.getEmailVerificationTokenHash());
        assertNotNull(user.getEmailVerificationExpiresAt());
    }

    // -- Workstream 4: verification delivery via MailPort --------------------

    private AuthServiceImpl serviceWithMailPort(MailPort mailPort, String verificationBaseUrl) {
        return new AuthServiceImpl(tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionRepository, passwordHasher, sessionTokenFactory,
                currentUserProvider, sessionService, new TotpService(), null, mailPort, verificationBaseUrl, null);
    }

    private TenantUser stubResendUser() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setEmailVerified(false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(
                new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null, false, List.of(), SessionScope.TENANT)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1")).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void resendVerificationSendsTokenByMailAndWithholdsRawToken() {
        TenantUser user = stubResendUser();
        java.util.concurrent.atomic.AtomicReference<MailPort.MailRequest> captured = new java.util.concurrent.atomic.AtomicReference<>();
        MailPort fake = req -> {
            captured.set(req);
            return MailPort.MailResult.sent();
        };

        EmailVerificationResponse response = serviceWithMailPort(fake, "https://app.test/")
                .resendVerification();

        assertNull(response.token(), "raw token must never be returned to the browser");
        assertTrue(response.emailSent());
        assertNotNull(captured.get());
        assertEquals("t1", captured.get().tenantId());
        assertEquals("a@corp.test", captured.get().to());
        assertEquals(MailPort.EMAIL_VERIFICATION, captured.get().category());
        assertTrue(captured.get().textBody().contains("https://app.test/verify-email?token="));
        String mailedToken = captured.get().textBody().split("token=")[1].split("\\s")[0];
        assertEquals(EmailVerificationTokens.hash(mailedToken), user.getEmailVerificationTokenHash(),
                "mailed token must be the token whose hash is stored");
    }

    @Test
    void resendVerificationNotConfiguredNeverExposesRawToken() {
        TenantUser user = stubResendUser();
        java.util.concurrent.atomic.AtomicReference<MailPort.MailRequest> captured = new java.util.concurrent.atomic.AtomicReference<>();
        MailPort fake = req -> {
            captured.set(req);
            return MailPort.MailResult.notConfigured("mail is not configured");
        };

        EmailVerificationResponse response = serviceWithMailPort(fake, "").resendVerification();

        assertNotNull(captured.get(), "consumer must still attempt delivery through the port");
        assertNull(response.token(), "unconfigured mail must not expose the verification token");
        assertFalse(response.emailSent());
        assertNotNull(user.getEmailVerificationTokenHash());
    }

    @Test
    void resendVerificationMailPortThrowingNeverExposesRawToken() {
        TenantUser user = stubResendUser();
        MailPort fake = req -> {
            throw new IllegalStateException("transport exploded");
        };

        EmailVerificationResponse response = serviceWithMailPort(fake, "").resendVerification();

        assertNull(response.token(), "a throwing port must never expose the verification token");
        assertFalse(response.emailSent());
        assertNotNull(user.getEmailVerificationTokenHash());
    }

    // -- MFA enrolment (Wave BI) -------------------------------------------

    private AuthServiceImpl mfaService(TenantUser user) {
        when(passwordHasher.matches("secret123", user.getPasswordHash())).thenReturn(true);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(
                new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE", "ACTIVE", null, false, List.of(), SessionScope.TENANT)));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1")).thenReturn(Optional.of(user));
        return new AuthServiceImpl(tenantUserRepository, platformUserRepository, tenantRoleRepository,
                sessionRepository, passwordHasher, sessionTokenFactory, currentUserProvider, sessionService, new TotpService());
    }

    @Test
    void mfaSetupStoresPendingSecretAndReturnsUriOnce() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        AuthServiceImpl svc = mfaService(user);

        MfaSetupResponse setup = svc.mfaSetup(new MfaSetupRequest("secret123"));
        assertNotNull(setup.secret());
        assertTrue(setup.otpauthUri().startsWith("otpauth://totp/WorkZenHR:a%40corp.test"));
        assertTrue(setup.otpauthUri().contains("secret=" + setup.secret()));
        assertEquals(false, setup.enabled());
        assertEquals(setup.secret(), user.getTotpSecret());
        assertEquals(Boolean.FALSE, user.getTotpEnabled());

        MfaStatusResponse status = svc.mfaStatus();
        assertEquals(false, status.enabled());
        assertEquals(true, status.pending());
    }

    @Test
    void mfaSetupRejectedWhenAlreadyEnabled() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setTotpEnabled(true);
        user.setTotpSecret("JBSWY3DPEHPK3PXP");
        AuthServiceImpl svc = mfaService(user);

        BusinessException ex = assertThrows(BusinessException.class, () -> svc.mfaSetup(new MfaSetupRequest("secret123")));
        assertEquals(409, ex.status());
    }

    @Test
    void mfaConfirmWrongCodeRejectedRightCodeEnables() {
        TotpService totp = new TotpService();
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        AuthServiceImpl svc = mfaService(user);
        String secret = svc.mfaSetup(new MfaSetupRequest("secret123")).secret();

        String wrong = totp.currentCode(secret, java.time.Instant.now().plusSeconds(300));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> svc.mfaConfirm(new MfaConfirmRequest(wrong)));
        assertEquals(401, ex.status());
        assertEquals(Boolean.FALSE, user.getTotpEnabled());

        String right = totp.currentCode(secret, java.time.Instant.now());
        MfaStatusResponse status = svc.mfaConfirm(new MfaConfirmRequest(right));
        assertEquals(true, status.enabled());
        assertEquals(false, status.pending());
        assertEquals(Boolean.TRUE, user.getTotpEnabled());
    }

    @Test
    void mfaConfirmWithoutPendingSetupRejected() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        AuthServiceImpl svc = mfaService(user);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> svc.mfaConfirm(new MfaConfirmRequest("123456")));
        assertEquals(400, ex.status());
    }

    @Test
    void mfaDisableRequiresPasswordAndClearsSecret() {
        TenantUser user = tenantUser("u1", "t1", "a@corp.test", "stored-hash-1", "ACTIVE", false);
        user.setTotpEnabled(true);
        user.setTotpSecret("JBSWY3DPEHPK3PXP");
        AuthServiceImpl svc = mfaService(user);
        when(passwordHasher.matches("wrong", "stored-hash-1")).thenReturn(false);
        when(passwordHasher.matches("secret123", "stored-hash-1")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> svc.mfaDisable(new MfaDisableRequest("wrong")));
        assertEquals(401, ex.status());
        assertEquals("JBSWY3DPEHPK3PXP", user.getTotpSecret());

        MfaStatusResponse status = svc.mfaDisable(new MfaDisableRequest("secret123"));
        assertEquals(false, status.enabled());
        assertNull(user.getTotpSecret());
        assertEquals(Boolean.FALSE, user.getTotpEnabled());
    }

    @Test
    void mfaEndpointsRequireSignedInTenantUser() {
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        BusinessException ex = assertThrows(BusinessException.class, service::mfaStatus);
        assertEquals(401, ex.status());
    }

}
