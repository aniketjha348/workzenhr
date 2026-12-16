package com.workzenhr.modules.auth.api;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.application.SessionPayloads;
import com.workzenhr.modules.auth.application.SessionTokenFactory;
import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Resolves the opaque DB-session token into {@link SessionContextHolder}.
 *
 * <p><b>Token transport (precedence order):</b> (1) the host-only
 * {@code workzenhr_session} cookie written by {@code AuthController} (an
 * empty cookie value is ignored and falls through), then (2) the
 * {@code X-Session-Token} header, then (3) {@code Authorization: Bearer
 * <token>} — the header fallbacks remain for non-browser clients. Tenant
 * identity is NEVER taken from headers/body/query — it comes from the
 * session row and the authenticated user row only. This filter never
 * blocks: missing/invalid/expired/revoked tokens (and missing or
 * non-ACTIVE users) simply continue the chain unauthenticated;
 * controllers/services enforce via {@code CurrentUserProvider.require*}.
 *
 * <p>CSRF: cookie-authenticated mutations must echo the {@code workzenhr_csrf}
 * cookie in {@code X-CSRF-Token}; the double-submit check runs in
 * {@link ServerIdentityBoundaryFilter} (see {@link CsrfSupport}).
 *
 * <p>Employee EXITED/soft-delete gates await the employees module contract
 * (docs/modules/auth.md §6) and are not checked here yet.
 */
@Component
public class AuthSessionFilter extends OncePerRequestFilter {

    static final String TOKEN_HEADER = "X-Session-Token";
    private static final String BEARER_PREFIX = "Bearer ";

    private final SessionRepository sessionRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final SessionTokenFactory sessionTokenFactory;

    public AuthSessionFilter(SessionRepository sessionRepository,
                             TenantUserRepository tenantUserRepository,
                             PlatformUserRepository platformUserRepository,
                             TenantRoleRepository tenantRoleRepository,
                             SessionTokenFactory sessionTokenFactory) {
        this.sessionRepository = sessionRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
        this.tenantRoleRepository = tenantRoleRepository;
        this.sessionTokenFactory = sessionTokenFactory;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = extractToken(request);
        if (token == null) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<Session> found = sessionRepository.findByTokenHashAndRevokedAtIsNull(
                sessionTokenFactory.hashToken(token));
        if (found.isEmpty() || !isLive(found.get())) {
            filterChain.doFilter(request, response);
            return;
        }

        Session session = found.get();
        Optional<CurrentUser> currentUser = buildCurrentUser(session);
        if (currentUser.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        SessionContextHolder.set(currentUser.get(), session.getId());
        try {
            filterChain.doFilter(request, response);
        } finally {
            SessionContextHolder.clear();
        }
    }

    private static boolean isLive(Session session) {
        return session.getExpiresAt() != null && session.getExpiresAt().isAfter(LocalDateTime.now());
    }

    private Optional<CurrentUser> buildCurrentUser(Session session) {
        if ("TENANT".equals(session.getUserType())) {
            return buildTenantUser(session);
        }
        if ("PLATFORM".equals(session.getUserType())) {
            return buildPlatformUser(session);
        }
        return Optional.empty();
    }

    private Optional<CurrentUser> buildTenantUser(Session session) {
        if (session.getTenantId() == null || session.getUserId() == null) {
            return Optional.empty();
        }
        Optional<TenantUser> found = tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull(
                session.getUserId(), session.getTenantId());
        if (found.isEmpty() || !"ACTIVE".equals(found.get().getStatus())) {
            return Optional.empty();
        }
        TenantUser user = found.get();
        List<String> permissions;
        if ("CUSTOM".equals(user.getRole()) && user.getCustomRoleId() != null) {
            List<String> custom = tenantRoleRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(user.getCustomRoleId(), user.getTenantId())
                    .map(role -> TenantPermissions.parseStoredPermissions(role.getPermissions()))
                    .orElseGet(List::of);
            permissions = TenantPermissions.resolve("CUSTOM", custom);
        } else {
            permissions = TenantPermissions.resolve(user.getRole());
        }
        CurrentUser currentUser = new CurrentUser(
                user.getId(), user.getTenantId(), user.getEmail(),
                SessionPayloads.displayName(user.getEmail()),
                user.getRole(), user.getStatus(), user.getEmployeeId(),
                Boolean.TRUE.equals(user.getMustChangePassword()),
                permissions, SessionScope.TENANT);
        return Optional.of(currentUser);
    }

    private Optional<CurrentUser> buildPlatformUser(Session session) {
        if (session.getUserId() == null) {
            return Optional.empty();
        }
        Optional<PlatformUser> found = platformUserRepository
                .findFirstByIdAndDeletedAtIsNull(session.getUserId());
        if (found.isEmpty() || !"ACTIVE".equals(found.get().getStatus())) {
            return Optional.empty();
        }
        PlatformUser user = found.get();
        CurrentUser currentUser = new CurrentUser(
                user.getId(), null, user.getEmail(), user.getName(),
                user.getRole(), user.getStatus(), null,
                Boolean.TRUE.equals(user.getMustChangePassword()),
                List.of(), SessionScope.PLATFORM);
        return Optional.of(currentUser);
    }

    /**
     * Precedence: {@code workzenhr_session} cookie first, then
     * {@code X-Session-Token}, then {@code Authorization: Bearer}. An empty
     * cookie value is ignored and falls through to the headers.
     */
    static String extractToken(HttpServletRequest request) {
        String cookieToken = extractCookieToken(request);
        if (cookieToken != null) {
            return cookieToken;
        }
        String headerToken = trimToNull(request.getHeader(TOKEN_HEADER));
        if (headerToken != null) {
            return headerToken;
        }
        String authorization = trimToNull(request.getHeader("Authorization"));
        if (authorization != null
                && authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return trimToNull(authorization.substring(BEARER_PREFIX.length()));
        }
        return null;
    }

    private static String extractCookieToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (SessionCookieSupport.NAME.equals(cookie.getName())) {
                String token = trimToNull(cookie.getValue());
                if (token != null) {
                    return token;
                }
                // Empty cookie ignored: keep scanning (another cookie of the
                // same name, if any) and otherwise fall through to headers.
            }
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
