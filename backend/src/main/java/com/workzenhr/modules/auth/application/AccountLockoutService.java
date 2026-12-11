package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Wave AE login-lockout counter handling extracted from {@link AuthServiceImpl}
 * (shared tenant+platform policy): locked pre-check, failure registration
 * (5 consecutive failures lock 15 min) and success reset.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected repositories and calls it inside its own transaction, so
 * saves join the facade transaction exactly as before.
 */
final class AccountLockoutService {

    static final int LOCKOUT_THRESHOLD = 5;
    static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);

    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;

    AccountLockoutService(TenantUserRepository tenantUserRepository,
                          PlatformUserRepository platformUserRepository) {
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
    }

    static boolean isLocked(Instant lockedUntil, Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Generic 403 for a locked account; no password/TOTP oracle. Expired locks fall through. */
    void assertNotLocked(Instant lockedUntil) {
        if (isLocked(lockedUntil, Instant.now())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "This account is temporarily locked. Try again later.");
        }
    }

    /** Locked-account pre-check over tenant login candidates, in candidate order. */
    void assertNoTenantLocked(List<TenantUser> candidates) {
        for (TenantUser candidate : candidates) {
            assertNotLocked(candidate.getLockedUntil());
        }
    }

    void registerTenantLoginFailure(TenantUser user) {
        int count = (user.getFailedLoginCount() == null ? 0 : user.getFailedLoginCount()) + 1;
        user.setFailedLoginCount(count);
        if (count >= LOCKOUT_THRESHOLD) {
            user.setLockedUntil(Instant.now().plus(LOCKOUT_DURATION));
        }
        tenantUserRepository.save(user);
    }

    void registerPlatformLoginFailure(PlatformUser user) {
        int count = (user.getFailedLoginCount() == null ? 0 : user.getFailedLoginCount()) + 1;
        user.setFailedLoginCount(count);
        if (count >= LOCKOUT_THRESHOLD) {
            user.setLockedUntil(Instant.now().plus(LOCKOUT_DURATION));
        }
        platformUserRepository.save(user);
    }

    void recordTenantLoginSuccess(TenantUser user, LocalDateTime now) {
        user.setLastLoginAt(now);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        tenantUserRepository.save(user);
    }

    void recordPlatformLoginSuccess(PlatformUser user, LocalDateTime now) {
        user.setLastLoginAt(now);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        platformUserRepository.save(user);
    }
}
