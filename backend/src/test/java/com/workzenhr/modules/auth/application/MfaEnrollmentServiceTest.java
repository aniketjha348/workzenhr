package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * MFA enrolment works for both authorization domains: tenant members (ESS
 * card) and platform operators (console card). A platform session must enrol
 * the platform_user row, never a tenant row.
 */
class MfaEnrollmentServiceTest {

    private TenantUserRepository tenantUserRepository;
    private PlatformUserRepository platformUserRepository;
    private CurrentUserProvider currentUserProvider;
    private PasswordHasher passwordHasher;
    private TotpService totpService;
    private MfaEnrollmentService service;

    @BeforeEach
    void setUp() {
        tenantUserRepository = mock(TenantUserRepository.class);
        platformUserRepository = mock(PlatformUserRepository.class);
        currentUserProvider = mock(CurrentUserProvider.class);
        passwordHasher = mock(PasswordHasher.class);
        totpService = mock(TotpService.class);
        service = new MfaEnrollmentService(tenantUserRepository, platformUserRepository,
                currentUserProvider, passwordHasher, totpService);
    }

    @Test
    void platformSetupWritesASecretToThePlatformUser() {
        PlatformUser operator = platformUser(null, false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.of(platformUser()));
        when(platformUserRepository.findById("p1")).thenReturn(Optional.of(operator));
        when(passwordHasher.matches("secret123", "stored-hash")).thenReturn(true);
        when(totpService.generateSecret()).thenReturn("BASE32SECRET");

        MfaSetupResponse response = service.mfaSetup(new MfaSetupRequest("secret123"));

        assertEquals("BASE32SECRET", response.secret());
        assertTrue(response.otpauthUri().startsWith("otpauth://totp/WorkZenHR:"));
        assertTrue(response.otpauthUri().contains("op%40workzenhr.test"));
        assertEquals("BASE32SECRET", operator.getTotpSecret());
        assertFalse(operator.getTotpEnabled());
        verify(platformUserRepository).save(operator);
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void setupRequiresTheCurrentPasswordBeforeGeneratingOrSavingASecret() {
        PlatformUser operator = platformUser(null, false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.of(platformUser()));
        when(platformUserRepository.findById("p1")).thenReturn(Optional.of(operator));
        when(passwordHasher.matches("wrong", "stored-hash")).thenReturn(false);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.mfaSetup(new MfaSetupRequest("wrong")));

        assertEquals(401, failure.status());
        verify(totpService, never()).generateSecret();
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void platformConfirmEnablesMfaAndPersistsTheReplayStep() {
        PlatformUser operator = platformUser("SECRET", false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.of(platformUser()));
        when(platformUserRepository.findById("p1")).thenReturn(Optional.of(operator));
        when(totpService.verifyStep(eq("SECRET"), eq("123456"), any())).thenReturn(777L);

        MfaStatusResponse response = service.mfaConfirm(new MfaConfirmRequest("123456"));

        assertTrue(response.enabled());
        assertTrue(operator.getTotpEnabled());
        assertEquals(777L, operator.getTotpLastStep());
        verify(platformUserRepository).save(operator);
    }

    @Test
    void replayOfTheLastAcceptedStepIsRejected() {
        PlatformUser operator = platformUser("SECRET", true);
        operator.setTotpLastStep(777L);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.of(platformUser()));
        when(platformUserRepository.findById("p1")).thenReturn(Optional.of(operator));
        when(totpService.verifyStep(eq("SECRET"), eq("123456"), any())).thenReturn(777L);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> service.mfaConfirm(new MfaConfirmRequest("123456")));
        assertEquals(401, failure.status());
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void platformDisableRequiresThePassword() {
        PlatformUser operator = platformUser("SECRET", true);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.of(platformUser()));
        when(platformUserRepository.findById("p1")).thenReturn(Optional.of(operator));
        when(passwordHasher.matches("wrong", "stored-hash")).thenReturn(false);
        when(passwordHasher.matches("secret123", "stored-hash")).thenReturn(true);

        assertThrows(BusinessException.class,
                () -> service.mfaDisable(new MfaDisableRequest("wrong")));

        MfaStatusResponse response = service.mfaDisable(new MfaDisableRequest("secret123"));

        assertFalse(response.enabled());
        assertFalse(Boolean.TRUE.equals(operator.getTotpEnabled()));
        assertEquals(null, operator.getTotpSecret());
        verify(platformUserRepository).save(operator);
    }

    @Test
    void tenantSessionStillEnrolsTheTenantUser() {
        TenantUser member = new TenantUser();
        member.setId("u1");
        member.setTenantId("t1");
        member.setEmail("a@corp.test");
        member.setPasswordHash("stored-hash");
        member.setTotpEnabled(false);
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(tenantUser()));
        when(tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull("u1", "t1"))
                .thenReturn(Optional.of(member));
        when(passwordHasher.matches("secret123", "stored-hash")).thenReturn(true);
        when(totpService.generateSecret()).thenReturn("TENANTSECRET");

        MfaSetupResponse response = service.mfaSetup(new MfaSetupRequest("secret123"));

        assertEquals("TENANTSECRET", response.secret());
        assertEquals("TENANTSECRET", member.getTotpSecret());
        verify(tenantUserRepository).save(member);
        verify(platformUserRepository, never()).save(any());
    }

    @Test
    void noSessionIs401() {
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.empty());
        when(currentUserProvider.currentPlatformUser()).thenReturn(Optional.empty());

        BusinessException failure = assertThrows(BusinessException.class, () -> service.mfaStatus());
        assertEquals(401, failure.status());
    }

    private static CurrentUser platformUser() {
        return new CurrentUser("p1", null, "op@workzenhr.test", "Operator", "OPERATIONS",
                "ACTIVE", null, false, List.of(), SessionScope.PLATFORM);
    }

    private static CurrentUser tenantUser() {
        return new CurrentUser("u1", "t1", "a@corp.test", "A", "EMPLOYEE",
                "ACTIVE", null, false, List.of("ess:access"), SessionScope.TENANT);
    }

    private static PlatformUser platformUser(String secret, boolean enabled) {
        PlatformUser user = new PlatformUser();
        user.setId("p1");
        user.setEmail("op@workzenhr.test");
        user.setPasswordHash("stored-hash");
        user.setRole("OPERATIONS");
        user.setStatus("ACTIVE");
        user.setTotpSecret(secret);
        user.setTotpEnabled(enabled);
        return user;
    }
}
