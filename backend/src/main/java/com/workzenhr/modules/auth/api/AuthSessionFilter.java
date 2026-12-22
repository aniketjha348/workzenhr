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
 * <p>Session lifetime (#21): {@code expires_at} is the absolute cap set at
 * creation; this filter additionally enforces an idle timeout - a session
 * whose last use (falling back to creation) is older than
 * {@code workzenhr.auth.session.idle-timeout} (default 8h) is revoked here
 * and the request continues unauthenticated. Activity refreshes
 * {@code last_used_at} at most once per minute.
 *
 * <p>Employee EXITED/soft-delete gates await the employees module contract
 * (docs/modules/auth.md §6) and are not checked here yet.
 */
@Component
public class AuthSessionFilter extends OncePerRequestFilter {

    static final String TOKEN_HEADER = "X-Session-Token";
    private static final String BEARER_PREFIX = "Bearer ";

    /** Touch throttle: refresh last_used_at at most once per minute per session. */
    private static final java.time.Duration TOUCH_INTERVAL = java.time.Duration.ofMinutes(1);

    /** Default idle bound when the property is absent (tests/back-compat). */
    static final java.time.Duration DEFAULT_IDLE_TIMEOUT = java.time.Duration.ofHours(8);

    private final SessionRepository sessionRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final SessionTokenFactory sessionTokenFactory;
    private final java.time.Duration idleTimeout;

    /** Test/back-compat wiring: default idle timeout. */
    public AuthSessionFilter(SessionRepository sessionRepository,
                             TenantUserRepository tenantUserRepository,
                             PlatformUserRepository platformUserRepository,
                             TenantRoleRepository tenantRoleRepository,
                             SessionTokenFactory sessionTokenFactory) {
        this(sessionRepository, tenantUserRepository, platformUserRepository,
                tenantRoleRepository, sessionTokenFactory, DEFAULT_IDLE_TIMEOUT);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AuthSessionFilter(SessionRepository sessionRepository,
                             TenantUserRepository tenantUserRepository,
                             PlatformUserRepository platformUserRepository,
                             TenantRoleRepository tenantRoleRepository,
                             SessionTokenFactory sessionTokenFactory,
                             @org.springframework.beans.factory.annotation.Value(
                                     "${workzenhr.auth.session.idle-timeout:PT8H}")
                             java.time.Duration idleTimeout) {
        this.sessionRepository = sessionRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
        this.tenantRoleRepository = tenantRoleRepository;
        this.sessionTokenFactory = sessionTokenFactory;
        this.idleTimeout = idleTimeout;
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
        if (isIdleExpired(session)) {
            // Idle bound (#21): the credential is still unexpired but unused
            // for too long - revoke it now so a stolen cookie cannot ride a
            // forgotten session, and continue unauthenticated. The session
            // holder must be bound first: the write transaction resolves its
            // RLS binding from it (platform sessions have no host tenant).
            if (currentUser.isPresent()) {
                SessionContextHolder.set(currentUser.get(), session.getId());
                try {
                    revokeQuietly(session);
                } finally {
                    SessionContextHolder.clear();
                }
            } else {
                revokeQuietly(session);
            }
            filterChain.doFilter(request, response);
            return;
        }
        if (currentUser.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        SessionContextHolder.set(currentUser.get(), session.getId());
        try {
            // Bind the session holder before the touch write so the RLS
            // transaction resolves from the session (a platform session on
            // the admin host has no host-derived tenant; an unbound touch
            // would fail transaction begin).
            touchQuietly(session);
            filterChain.doFilter(request, response);
        } finally {
            SessionContextHolder.clear();
        }
    }

    private static boolean isLive(Session session) {
        return session.getExpiresAt() != null && session.getExpiresAt().isAfter(LocalDateTime.now());
    }

    /** True when the last activity (falling back to creation) is older than the idle timeout. */
    private boolean isIdleExpired(Session session) {
        LocalDateTime last = session.getLastUsedAt() != null
                ? session.getLastUsedAt()
                : session.getCreatedAt();
        return last != null && last.plus(idleTimeout).isBefore(LocalDateTime.now());
    }

    private void revokeQuietly(Session session) {
        try {
            session.setRevokedAt(LocalDateTime.now());
            sessionRepository.save(session);
        } catch (RuntimeException ex) {
            // Never turn a session check into a 500: the request continues
            // unauthenticated and the next one re-checks the row.
            org.slf4j.LoggerFactory.getLogger(AuthSessionFilter.class)
                    .debug("Idle session revoke failed sessionId={}", session.getId(), ex);
        }
    }

    /** Throttled sliding touch so a long-lived session never keeps writing per request. */
    private void touchQuietly(Session session) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = session.getLastUsedAt();
        if (last != null && last.plus(TOUCH_INTERVAL).isAfter(now)) {
            return;
        }
        try {
            session.setLastUsedAt(now);
            sessionRepository.save(session);
        } catch (RuntimeException ex) {
            org.slf4j.LoggerFactory.getLogger(AuthSessionFilter.class)
                    .debug("Session touch failed sessionId={}", session.getId(), ex);
        }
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
                permissions, SessionScope.TENANT,
                user.getEmailVerified() == null || Boolean.TRUE.equals(user.getEmailVerified()),
                Boolean.TRUE.equals(user.getEmailVerificationDelivered()));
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
