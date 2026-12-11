package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Self-service TOTP (MFA) enrolment extracted from {@link AuthServiceImpl}:
 * setup (fresh pending secret returned once with otpauth URI), confirm,
 * disable (password-gated) and status. Login-time TOTP verification stays in
 * the facade's login orchestration.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected dependencies and calls it inside its own transaction, so
 * saves join the facade transaction exactly as before.
 */
final class MfaEnrollmentService {

    private final TenantUserRepository tenantUserRepository;
    private final CurrentUserProvider currentUserProvider;
    private final PasswordHasher passwordHasher;
    private final TotpService totpService;

    MfaEnrollmentService(TenantUserRepository tenantUserRepository,
                         CurrentUserProvider currentUserProvider,
                         PasswordHasher passwordHasher,
                         TotpService totpService) {
        this.tenantUserRepository = tenantUserRepository;
        this.currentUserProvider = currentUserProvider;
        this.passwordHasher = passwordHasher;
        this.totpService = totpService;
    }

    MfaSetupResponse mfaSetup() {
        TenantUser user = requireSignedInTenantUser();
        if (Boolean.TRUE.equals(user.getTotpEnabled())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Two-factor authentication is already enabled. Disable it before re-enrolling.");
        }
        String secret = totpService.generateSecret();
        user.setTotpSecret(secret);
        user.setTotpEnabled(false);
        // A fresh secret starts a fresh replay window.
        user.setTotpLastStep(null);
        user.setUpdatedAt(LocalDateTime.now());
        tenantUserRepository.save(user);
        String account = user.getEmail() == null ? "user" : user.getEmail();
        String uri = "otpauth://totp/WorkZenHR:" + urlEncode(account)
                + "?secret=" + secret + "&issuer=WorkZenHR&digits=6&period=30";
        // Raw secret returned exactly once here; status endpoints never expose it.
        return new MfaSetupResponse(secret, uri, false);
    }

    MfaStatusResponse mfaConfirm(MfaConfirmRequest request) {
        TenantUser user = requireSignedInTenantUser();
        String code = request == null ? null : request.code();
        if (user.getTotpSecret() == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "No pending two-factor enrolment. Start setup first.");
        }
        long step = totpService.verifyStep(user.getTotpSecret(), code, Instant.now());
        if (step < 0 || TotpService.isReplay(step, user.getTotpLastStep())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "That code is incorrect, expired or already used. Try again.");
        }
        user.setTotpLastStep(step);
        user.setTotpEnabled(true);
        user.setUpdatedAt(LocalDateTime.now());
        tenantUserRepository.save(user);
        return new MfaStatusResponse(true, false);
    }

    MfaStatusResponse mfaDisable(MfaDisableRequest request) {
        TenantUser user = requireSignedInTenantUser();
        String password = request == null ? null : request.password();
        if (!passwordHasher.matches(password, user.getPasswordHash())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Password is incorrect.");
        }
        user.setTotpEnabled(false);
        user.setTotpSecret(null);
        user.setTotpLastStep(null);
        user.setUpdatedAt(LocalDateTime.now());
        tenantUserRepository.save(user);
        return new MfaStatusResponse(false, false);
    }

    MfaStatusResponse mfaStatus() {
        TenantUser user = requireSignedInTenantUser();
        return mfaStatusOf(user);
    }

    private TenantUser requireSignedInTenantUser() {
        CurrentUser current = currentUserProvider.currentTenantUser()
                .orElseThrow(() -> new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
        return tenantUserRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(current.userId(), current.tenantId())
                .orElseThrow(() -> new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
    }

    private static MfaStatusResponse mfaStatusOf(TenantUser user) {
        boolean enabled = Boolean.TRUE.equals(user.getTotpEnabled());
        boolean pending = !enabled && user.getTotpSecret() != null;
        return new MfaStatusResponse(enabled, pending);
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
    }
}
