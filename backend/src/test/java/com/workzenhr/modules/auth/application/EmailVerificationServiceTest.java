package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.MailPort;
import org.junit.jupiter.api.Test;

/**
 * Direct MailPort-semantics checks for the extracted
 * {@link EmailVerificationService}: the raw token is withheld iff the mail
 * result is {@code SENT}; every other outcome (FAILED / INVALID / null
 * result, and a throwing port) keeps the out-of-band token return. The
 * SENT / NOT_CONFIGURED / throwing cases through the facade are covered by
 * {@link AuthServiceImplTest}.
 */
class EmailVerificationServiceTest {

    private static TenantUser tenantUser() {
        TenantUser user = new TenantUser();
        user.setId("u1");
        user.setTenantId("t1");
        user.setEmail("a@corp.test");
        user.setPasswordHash("stored-hash-1");
        user.setRole("EMPLOYEE");
        user.setStatus("ACTIVE");
        user.setMustChangePassword(false);
        user.setEmailVerified(false);
        return user;
    }

    private static EmailVerificationService service(TenantUserRepository repo, MailPort mailPort) {
        return new EmailVerificationService(repo, mailPort, "");
    }

    /** Fake mail port whose delivery result a test can change; defaults to a successful send. */
    private static final class MutableMailPort implements MailPort {
        private MailResult result = MailResult.sent();

        void set(MailResult result) {
            this.result = result;
        }

        @Override
        public MailResult send(MailRequest request) {
            return result;
        }
    }

    @Test
    void resendFailedMailKeepsOutOfBandToken() {
        TenantUser user = tenantUser();
        TenantUserRepository repo = mock(TenantUserRepository.class);
        EmailVerificationService svc = service(repo, req -> MailPort.MailResult.failed("transport rejected"));

        EmailVerificationResponse response = svc.resendVerification(user);

        assertNull(response.token(), "failed delivery must never expose the raw token");
        assertFalse(response.emailSent());
        assertNotNull(user.getEmailVerificationTokenHash());
        assertNotNull(user.getEmailVerificationExpiresAt());
    }

    @Test
    void resendInvalidMailKeepsOutOfBandToken() {
        TenantUser user = tenantUser();
        TenantUserRepository repo = mock(TenantUserRepository.class);
        EmailVerificationService svc = service(repo, req -> MailPort.MailResult.invalid("missing recipient"));

        EmailVerificationResponse response = svc.resendVerification(user);

        assertNull(response.token(), "invalid delivery must never expose the raw token");
        assertFalse(response.emailSent());
        assertNotNull(user.getEmailVerificationTokenHash());
    }

    @Test
    void resendNullMailResultKeepsOutOfBandToken() {
        TenantUser user = tenantUser();
        TenantUserRepository repo = mock(TenantUserRepository.class);
        EmailVerificationService svc = service(repo, req -> null);

        EmailVerificationResponse response = svc.resendVerification(user);

        assertNull(response.token(), "a null mail result must never expose the raw token");
        assertFalse(response.emailSent());
        assertNotNull(user.getEmailVerificationTokenHash());
    }

    @Test
    void alreadyVerifiedUserDoesNotReceiveAnotherVerificationToken() {
        TenantUser user = tenantUser();
        user.setEmailVerified(true);
        TenantUserRepository repo = mock(TenantUserRepository.class);
        java.util.concurrent.atomic.AtomicBoolean delivered = new java.util.concurrent.atomic.AtomicBoolean();
        EmailVerificationService svc = service(repo, req -> {
            delivered.set(true);
            return MailPort.MailResult.sent();
        });

        EmailVerificationResponse response = svc.resendVerification(user);

        assertTrue(response.verified());
        assertNull(response.token());
        assertFalse(response.emailSent());
        assertFalse(delivered.get());
        verify(repo, never()).save(user);
    }

    @Test
    void resendSentMailWithholdsRawToken() {
        TenantUser user = tenantUser();
        TenantUserRepository repo = mock(TenantUserRepository.class);
        java.util.concurrent.atomic.AtomicReference<MailPort.MailRequest> captured =
                new java.util.concurrent.atomic.AtomicReference<>();
        EmailVerificationService svc = service(repo, req -> {
            captured.set(req);
            return MailPort.MailResult.sent();
        });

        EmailVerificationResponse response = svc.resendVerification(user);

        assertNull(response.token(), "raw token must never be returned to the caller");
        assertTrue(response.emailSent());
        assertNotNull(captured.get());
        assertEquals(MailPort.EMAIL_VERIFICATION, captured.get().category());
        String mailedToken = captured.get().textBody().split("verification token:\n")[1].split("\\s")[0];
        assertEquals(EmailVerificationTokens.hash(mailedToken), user.getEmailVerificationTokenHash(),
                "mailed token must be the token whose hash is stored");
    }

    @Test
    void resendMarksDeliveredOnlyAfterSuccessfulSend() {
        TenantUser user = tenantUser();
        TenantUserRepository repo = mock(TenantUserRepository.class);
        MutableMailPort mail = new MutableMailPort();
        mail.set(MailPort.MailResult.sent());

        service(repo, mail).resendVerification(user);

        assertEquals(Boolean.TRUE, user.getEmailVerificationDelivered());
    }

    @Test
    void failedResendNeverClearsDelivered() {
        TenantUser user = tenantUser();
        user.setEmailVerificationDelivered(true);
        TenantUserRepository repo = mock(TenantUserRepository.class);
        MutableMailPort mail = new MutableMailPort();
        mail.set(MailPort.MailResult.failed("554 mailbox unavailable"));

        service(repo, mail).resendVerification(user);

        assertEquals(Boolean.TRUE, user.getEmailVerificationDelivered());
    }
}
