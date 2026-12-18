package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Email OTP second factor: default off, verified users without TOTP only,
 * hashed short-lived challenges, attempt cap, cooldown and no challenge when
 * the mail cannot be delivered.
 */
class LoginEmailOtpServiceTest {

    private static final Pattern SIX_DIGITS = Pattern.compile("\\b(\\d{6})\\b");

    private TenantUserRepository tenantUserRepository;
    private MailPort mailPort;
    private PlatformSettingsPort platformSettingsPort;
    private LoginEmailOtpService service;

    @BeforeEach
    void setUp() {
        tenantUserRepository = mock(TenantUserRepository.class);
        mailPort = mock(MailPort.class);
        platformSettingsPort = mock(PlatformSettingsPort.class);
        service = new LoginEmailOtpService(tenantUserRepository, mailPort, platformSettingsPort);
    }

    private void settings(Map<String, Boolean> features) {
        when(platformSettingsPort.currentSettings())
                .thenReturn(Optional.of(new PlatformSettingsData(features, false, null)));
    }

    private static TenantUser user() {
        TenantUser user = new TenantUser();
        user.setTenantId("t1");
        user.setEmail("a@corp.test");
        user.setEmailVerified(true);
        user.setTotpEnabled(false);
        return user;
    }

    // ------------------------------------------------------------ policy

    @Test
    void disabledByDefaultAndWhenTheFlagIsFalse() {
        settings(Map.of());
        assertFalse(service.enabled());
        when(platformSettingsPort.currentSettings())
                .thenReturn(Optional.of(new PlatformSettingsData(
                        Map.of(LoginEmailOtpService.FEATURE_KEY, false), false, null)));
        assertFalse(service.enabled());
        assertFalse(service.required(user()));
    }

    @Test
    void enabledByTheAdminFlag() {
        settings(Map.of(LoginEmailOtpService.FEATURE_KEY, true));
        assertTrue(service.enabled());
        assertTrue(service.required(user()));
    }

    @Test
    void settingsFailureIsTreatedAsDisabled() {
        when(platformSettingsPort.currentSettings())
                .thenThrow(new IllegalStateException("settings store down"));
        assertFalse(service.enabled());
        assertFalse(service.required(user()));
    }

    @Test
    void totpEnrolledOrUnverifiedUsersAreNotRequired() {
        settings(Map.of(LoginEmailOtpService.FEATURE_KEY, true));
        TenantUser totpUser = user();
        totpUser.setTotpEnabled(true);
        assertFalse(service.required(totpUser));
        TenantUser unverified = user();
        unverified.setEmailVerified(false);
        assertFalse(service.required(unverified));
        assertFalse(service.required(null));
    }

    // ------------------------------------------------------------- issue

    @Test
    void issueStoresOnlyTheHashAndMailsTheCode() {
        when(mailPort.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());
        TenantUser user = user();

        service.issue(user);

        ArgumentCaptor<MailPort.MailRequest> mail =
                ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort).send(mail.capture());
        assertEquals("a@corp.test", mail.getValue().to());
        Matcher matcher = SIX_DIGITS.matcher(mail.getValue().textBody());
        assertTrue(matcher.find(), "mail body must carry the 6-digit code");
        String code = matcher.group(1);
        assertNotNull(user.getLoginOtpHash());
        assertFalse(code.equals(user.getLoginOtpHash()), "raw code must never be stored");
        assertEquals(EmailVerificationTokens.hash(code), user.getLoginOtpHash());
        assertNotNull(user.getLoginOtpExpiresAt());
        assertTrue(user.getLoginOtpExpiresAt().isAfter(Instant.now().plusSeconds(8 * 60)));
        assertEquals(0, user.getLoginOtpAttempts());
        verify(tenantUserRepository).save(user);
    }

    @Test
    void issueWithinCooldownDoesNotMailAgain() {
        when(mailPort.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());
        TenantUser user = user();
        service.issue(user);
        String firstHash = user.getLoginOtpHash();

        service.issue(user);

        verify(mailPort).send(any(MailPort.MailRequest.class));
        assertEquals(firstHash, user.getLoginOtpHash());
    }

    @Test
    void issueWithoutDeliverableMailClearsTheChallengeAndFailsLoudly() {
        when(mailPort.send(any(MailPort.MailRequest.class)))
                .thenReturn(MailPort.MailResult.notConfigured("no smtp"));
        TenantUser user = user();

        BusinessException ex = assertThrows(BusinessException.class, () -> service.issue(user));

        assertEquals("EMAIL_OTP_UNAVAILABLE", ex.errorCode());
        assertEquals(503, ex.status());
        assertNull(user.getLoginOtpHash());
        assertNull(user.getLoginOtpExpiresAt());
    }

    // ------------------------------------------------------------ verify

    private static TenantUser userWithCode(String code, Instant expiresAt, int attempts) {
        TenantUser user = user();
        user.setLoginOtpHash(EmailVerificationTokens.hash(code));
        user.setLoginOtpExpiresAt(expiresAt);
        user.setLoginOtpAttempts(attempts);
        user.setLoginOtpSentAt(Instant.now());
        return user;
    }

    @Test
    void verifyAcceptsTheCorrectCodeAndClearsIt() {
        TenantUser user = userWithCode("123456", Instant.now().plusSeconds(300), 0);

        service.verify(user, "123456");

        assertNull(user.getLoginOtpHash());
        assertNull(user.getLoginOtpExpiresAt());
        assertEquals(0, user.getLoginOtpAttempts());
        verify(tenantUserRepository).save(user);
    }

    @Test
    void wrongCodeIncrementsAttemptsAndExpiresTheChallengeAtTheCap() {
        TenantUser user = userWithCode("123456", Instant.now().plusSeconds(300), 0);

        BusinessException first = assertThrows(BusinessException.class,
                () -> service.verify(user, "000000"));
        assertEquals(401, first.status());
        assertEquals(1, user.getLoginOtpAttempts());
        assertNotNull(user.getLoginOtpHash());

        user.setLoginOtpAttempts(LoginEmailOtpService.MAX_ATTEMPTS - 1);
        assertThrows(BusinessException.class, () -> service.verify(user, "000000"));
        assertNull(user.getLoginOtpHash());
    }

    @Test
    void expiredOrMissingChallengeIsRejectedAndCleared() {
        TenantUser expired = userWithCode("123456", Instant.now().minusSeconds(1), 0);
        assertThrows(BusinessException.class, () -> service.verify(expired, "123456"));
        assertNull(expired.getLoginOtpHash());

        TenantUser none = user();
        assertThrows(BusinessException.class, () -> service.verify(none, "123456"));
    }
}
