package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.platformadmin.application.PlatformActorContextDto;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * Bridge from the authenticated platform session to the platform-admin actor
 * context (TS {@code requirePlatformContext}).
 *
 * <p>Identity comes from the auth session resolved by
 * {@code AuthSessionFilter} and exposed through {@link CurrentUserProvider} —
 * the same source every other controller uses — never from a header or an
 * ambient Spring Security context (nothing populates that in this app). The
 * per-route minimum platform role (SUPPORT+ / OPERATIONS+ / SUPER_ADMIN) is
 * enforced here, because an ungated platform console would let any signed-in
 * platform user suspend tenants, mint logins or reset passwords.
 *
 * <p>Platform role ranking (TS {@code PLATFORM_ROLE_RANK}):
 * {@code SUPER_ADMIN} 3 &gt; {@code OPERATIONS} 2 &gt; {@code SUPPORT} 1.
 */
final class PlatformActorResolver {

    static final String SUPPORT = "SUPPORT";
    static final String OPERATIONS = "OPERATIONS";
    static final String SUPER_ADMIN = "SUPER_ADMIN";

    private PlatformActorResolver() {
    }

    /** Resolve the caller, or throw 401 when no platform session is present. */
    static PlatformActorContextDto actor() {
        return requirePlatformUser(SUPPORT);
    }

    /** Resolve the caller and require at least {@code minRole}, else 403. */
    static PlatformActorContextDto requirePlatformUser(String minRole) {
        CurrentUser user = platformUserOrNull();
        if (user == null) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue.");
        }
        // Same gate as CurrentUserProviderImpl: a temporary-password session
        // must change its password before it can use console APIs.
        if (user.mustChangePassword()) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Change your temporary password before continuing.");
        }
        if (!roleSatisfies(user.role(), minRole)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "This action requires the " + minRole + " platform role or higher.");
        }
        return new PlatformActorContextDto(user.userId(), user.email(),
                user.role() == null ? minRole : user.role());
    }

    /**
     * The platform session of this request. {@code SessionContextHolder} is
     * populated by {@code AuthSessionFilter} on the same thread, so reading it
     * here keeps controllers' constructor signatures untouched.
     */
    private static CurrentUser platformUserOrNull() {
        return SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.PLATFORM)
                .orElse(null);
    }

    /** True when {@code role} is at least {@code minRole} in the platform hierarchy. */
    static boolean roleSatisfies(String role, String minRole) {
        int rank = platformRank(role);
        int required = platformRank(minRole);
        return rank >= required && rank > 0;
    }

    static int platformRank(String role) {
        if (role == null) {
            return 0;
        }
        return switch (role) {
            case SUPER_ADMIN -> 3;
            case OPERATIONS -> 2;
            case SUPPORT -> 1;
            default -> 0;
        };
    }

    /** Ordered roles this actor may assign/act on (strictly below its own). */
    static List<String> assignableRoles(String actorRole) {
        int actorRank = platformRank(actorRole);
        return List.of(SUPER_ADMIN, OPERATIONS, SUPPORT).stream()
                .filter(candidate -> platformRank(candidate) < actorRank)
                .toList();
    }

    static String clientIp(HttpServletRequest request) {
        // Forwarded headers are honoured only by the trusted proxy; the raw
        // remote address is what the app can actually attest.
        return request == null ? null : request.getRemoteAddr();
    }

    static int clampPage(int page) {
        return Math.max(page, 1);
    }

    /** TS zod: pageSize min 1, transformed to at most 100, default 15. */
    static int clampPageSize(int pageSize) {
        return Math.min(Math.max(pageSize, 1), 100);
    }
}
