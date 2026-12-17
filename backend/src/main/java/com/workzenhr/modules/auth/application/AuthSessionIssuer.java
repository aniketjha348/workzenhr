package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Session issuing/revocation extracted from {@link AuthServiceImpl}: creates
 * the DB session row with the hashed opaque token (raw token handed once to
 * the HTTP layer via {@link IssuedTokenHolder}) and revokes a user's other
 * sessions (keeping the current one) after a password change.
 *
 * <p>Deliberately a plain package-private helper, not a Spring bean and not
 * {@code @Transactional}: {@code AuthServiceImpl} instantiates it from its
 * already-injected dependencies and calls it inside its own transaction, so
 * saves join the facade transaction exactly as before.
 */
final class AuthSessionIssuer {

    private static final int USER_AGENT_MAX = 250;

    private final SessionRepository sessionRepository;
    private final SessionTokenFactory sessionTokenFactory;
    private final SessionService sessionService;

    AuthSessionIssuer(SessionRepository sessionRepository,
                      SessionTokenFactory sessionTokenFactory,
                      SessionService sessionService) {
        this.sessionRepository = sessionRepository;
        this.sessionTokenFactory = sessionTokenFactory;
        this.sessionService = sessionService;
    }

    void createSession(SessionScope scope, String userId, String tenantId, String role,
                       AuthAttemptContext context, LocalDateTime now) {
        String token = sessionTokenFactory.newToken();
        Session session = new Session();
        session.setUserType(scope.name());
        session.setUserId(userId);
        session.setTenantId(tenantId);
        session.setRole(role);
        session.setTokenHash(sessionTokenFactory.hashToken(token));
        session.setExpiresAt(now.plus(sessionTokenFactory.timeToLive()));
        session.setCreatedAt(now);
        session.setUserAgent(truncate(context == null ? null : context.userAgent(), USER_AGENT_MAX));
        session.setIp(context == null ? null : context.ip());
        sessionRepository.save(session);
        IssuedTokenHolder.set(token);
        // The raw token is intentionally not returned in the DTOs (TS parity:
        // it travels in the httpOnly workzenhr_session cookie) and only its
        // hash is stored above. Hand the raw token to the HTTP layer exactly
        // once via IssuedTokenHolder; AuthController consumes it after a
        // successful response and clears it in a finally block. Password
        // change mints no session, so it never deposits a token here.
    }

    void revokeOtherSessions(SessionScope scope, String userId) {
        Optional<String> keepSessionId = sessionService.currentSessionId(scope);
        List<Session> live = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(
                scope.name(), userId);
        if (live == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (Session session : live) {
            if (keepSessionId.isPresent() && keepSessionId.get().equals(session.getId())) {
                continue;
            }
            session.setRevokedAt(now);
            sessionRepository.save(session);
        }
    }

    /**
     * Revokes every live session of a user in one domain. Used by an
     * unauthenticated password reset: no session is the caller's to keep.
     */
    void revokeAllSessions(SessionScope scope, String userId) {
        List<Session> live = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(
                scope.name(), userId);
        if (live == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (Session session : live) {
            session.setRevokedAt(now);
            sessionRepository.save(session);
        }
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
