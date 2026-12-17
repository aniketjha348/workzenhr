package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Self-service TOTP (MFA) enrolment extracted from {@link AuthServiceImpl}:
 * setup (fresh pending secret returned once with otpauth URI), confirm,
 * disable (password-gated) and status. Login-time TOTP verification stays in
 * the facade's login orchestration.
 *
 * <p>Works for both authorization domains: the session scope decides which
 * account row is enrolled (tenant user or platform operator). The
 * {@code /api/v1/auth/mfa/*} endpoints are therefore identical for both — the
 * operator console reuses the same card as the tenant ESS page.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected dependencies and calls it inside its own transaction, so
 * saves join the facade transaction exactly as before.
 */
final class MfaEnrollmentService {

    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;
    private final CurrentUserProvider currentUserProvider;
    private final PasswordHasher passwordHasher;
    private final TotpService totpService;
    private final TotpSecretCipher secretCipher;

    MfaEnrollmentService(TenantUserRepository tenantUserRepository,
                         PlatformUserRepository platformUserRepository,
                         CurrentUserProvider currentUserProvider,
                         PasswordHasher passwordHasher,
                         TotpService totpService) {
        this(tenantUserRepository, platformUserRepository, currentUserProvider, passwordHasher,
                totpService, TotpSecretCipher.plain());
    }

    MfaEnrollmentService(TenantUserRepository tenantUserRepository,
                         PlatformUserRepository platformUserRepository,
                         CurrentUserProvider currentUserProvider,
                         PasswordHasher passwordHasher,
                         TotpService totpService,
                         TotpSecretCipher secretCipher) {
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
        this.currentUserProvider = currentUserProvider;
        this.passwordHasher = passwordHasher;
        this.totpService = totpService;
        this.secretCipher = secretCipher == null ? TotpSecretCipher.plain() : secretCipher;
    }

    MfaSetupResponse mfaSetup(MfaSetupRequest request) {
        MfaSubject subject = requireSignedInSubject();
        String password = request == null ? null : request.password();
        if (!passwordHasher.matches(password, subject.passwordHash())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "Password is incorrect. Re-enter your password to set up an authenticator.");
        }
        if (Boolean.TRUE.equals(subject.enabled())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Two-factor authentication is already enabled. Disable it before re-enrolling.");
        }
        String secret = totpService.generateSecret();
        subject.setSecret(secret);
        subject.setEnabled(false);
        // A fresh secret starts a fresh replay window.
        subject.setLastStep(null);
        subject.save();
        String account = subject.email() == null ? "user" : subject.email();
        String uri = "otpauth://totp/WorkZenHR:" + urlEncode(account)
                + "?secret=" + secret + "&issuer=WorkZenHR&digits=6&period=30";
        // Raw secret returned exactly once here; status endpoints never expose it.
        return new MfaSetupResponse(secret, uri, false);
    }

    MfaStatusResponse mfaConfirm(MfaConfirmRequest request) {
        MfaSubject subject = requireSignedInSubject();
        String code = request == null ? null : request.code();
        if (subject.secret() == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "No pending two-factor enrolment. Start setup first.");
        }
        long step = totpService.verifyStep(subject.secret(), code, Instant.now());
        if (step < 0 || TotpService.isReplay(step, subject.lastStep())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "That code is incorrect, expired or already used. Try again.");
        }
        subject.setLastStep(step);
        subject.setEnabled(true);
        subject.save();
        return new MfaStatusResponse(true, false);
    }

    MfaStatusResponse mfaDisable(MfaDisableRequest request) {
        MfaSubject subject = requireSignedInSubject();
        String password = request == null ? null : request.password();
        if (!passwordHasher.matches(password, subject.passwordHash())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Password is incorrect.");
        }
        subject.setEnabled(false);
        subject.setSecret(null);
        subject.setLastStep(null);
        subject.save();
        return new MfaStatusResponse(false, false);
    }

    MfaStatusResponse mfaStatus() {
        MfaSubject subject = requireSignedInSubject();
        boolean enabled = Boolean.TRUE.equals(subject.enabled());
        boolean pending = !enabled && subject.secret() != null;
        return new MfaStatusResponse(enabled, pending);
    }

    /**
     * Resolves the signed-in account in whichever domain the session belongs
     * to. Platform sessions enrol the operator row; tenant sessions enrol the
     * linked member row (exactly the previous tenant-only behaviour).
     */
    private MfaSubject requireSignedInSubject() {
        var tenant = currentUserProvider.currentTenantUser();
        if (tenant.isPresent()) {
            CurrentUser current = tenant.get();
            TenantUser user = tenantUserRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(current.userId(), current.tenantId())
                    .orElseThrow(MfaEnrollmentService::unauthenticated);
            return new TenantSubject(user, tenantUserRepository, secretCipher);
        }
        var platform = currentUserProvider.currentPlatformUser();
        if (platform.isPresent()) {
            CurrentUser current = platform.get();
            PlatformUser user = platformUserRepository.findById(current.userId())
                    .filter(candidate -> candidate.getDeletedAt() == null)
                    .orElseThrow(MfaEnrollmentService::unauthenticated);
            return new PlatformSubject(user, platformUserRepository, secretCipher);
        }
        throw unauthenticated();
    }

    private static BusinessException unauthenticated() {
        return new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue.");
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
    }

    /** Uniform view over the two account types (tenant member / platform operator). */
    private interface MfaSubject {
        String email();

        String passwordHash();

        String secret();

        Boolean enabled();

        Long lastStep();

        void setSecret(String secret);

        void setEnabled(Boolean enabled);

        void setLastStep(Long step);

        void save();
    }

    private static final class TenantSubject implements MfaSubject {
        private final TenantUser user;
        private final TenantUserRepository repository;
        private final TotpSecretCipher secretCipher;

        TenantSubject(TenantUser user, TenantUserRepository repository, TotpSecretCipher secretCipher) {
            this.user = user;
            this.repository = repository;
            this.secretCipher = secretCipher;
        }

        @Override
        public String email() {
            return user.getEmail();
        }

        @Override
        public String passwordHash() {
            return user.getPasswordHash();
        }

        @Override
        public String secret() {
            return secretCipher.decrypt(user.getTotpSecret());
        }

        @Override
        public Boolean enabled() {
            return user.getTotpEnabled();
        }

        @Override
        public Long lastStep() {
            return user.getTotpLastStep();
        }

        @Override
        public void setSecret(String secret) {
            user.setTotpSecret(secretCipher.encrypt(secret));
        }

        @Override
        public void setEnabled(Boolean enabled) {
            user.setTotpEnabled(enabled);
        }

        @Override
        public void setLastStep(Long step) {
            user.setTotpLastStep(step);
        }

        @Override
        public void save() {
            user.setUpdatedAt(LocalDateTime.now());
            repository.save(user);
        }
    }

    private static final class PlatformSubject implements MfaSubject {
        private final PlatformUser user;
        private final PlatformUserRepository repository;
        private final TotpSecretCipher secretCipher;

        PlatformSubject(PlatformUser user, PlatformUserRepository repository, TotpSecretCipher secretCipher) {
            this.user = user;
            this.repository = repository;
            this.secretCipher = secretCipher;
        }

        @Override
        public String email() {
            return user.getEmail();
        }

        @Override
        public String passwordHash() {
            return user.getPasswordHash();
        }

        @Override
        public String secret() {
            return secretCipher.decrypt(user.getTotpSecret());
        }

        @Override
        public Boolean enabled() {
            return user.getTotpEnabled();
        }

        @Override
        public Long lastStep() {
            return user.getTotpLastStep();
        }

        @Override
        public void setSecret(String secret) {
            user.setTotpSecret(secretCipher.encrypt(secret));
        }

        @Override
        public void setEnabled(Boolean enabled) {
            user.setTotpEnabled(enabled);
        }

        @Override
        public void setLastStep(Long step) {
            user.setTotpLastStep(step);
        }

        @Override
        public void save() {
            user.setUpdatedAt(LocalDateTime.now());
            repository.save(user);
        }
    }
}
