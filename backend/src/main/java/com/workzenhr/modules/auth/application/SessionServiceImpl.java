package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SessionService} over {@link SessionContextHolder} + DB sessions.
 * {@code getMe} builds payloads from the identity the filter already
 * resolved for this request (ACTIVE/non-deleted were enforced there);
 * {@code logout} revokes only the named scope's session row and is a no-op
 * when signed out of that scope, per the interface contract.
 */
@Service
@Transactional
public class SessionServiceImpl implements SessionService {

    private final SessionRepository sessionRepository;
    private final TenantSessionInfoService tenantSessionInfoService;

    /** Test/back-compat constructor: session payloads fall back to the stub block. */
    public SessionServiceImpl(SessionRepository sessionRepository) {
        this(sessionRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SessionServiceImpl(SessionRepository sessionRepository,
                              TenantSessionInfoService tenantSessionInfoService) {
        this.sessionRepository = sessionRepository;
        this.tenantSessionInfoService = tenantSessionInfoService;
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponse getMe() {
        Optional<CurrentUser> tenantUser = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.TENANT);
        Optional<CurrentUser> platformUser = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == SessionScope.PLATFORM);

        TenantSessionResponse tenant = tenantUser.map(this::tenantPayload).orElse(null);
        PlatformSessionResponse platform = platformUser.map(SessionServiceImpl::platformPayload).orElse(null);

        String userType = tenant != null ? "tenant" : (platform != null ? "platform" : "none");
        return new MeResponse(userType, tenant, platform);
    }

    @Override
    public LogoutResponse logout(SessionScope scope) {
        Optional<CurrentUser> current = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == scope);
        if (current.isPresent()) {
            SessionContextHolder.currentSessionId().ifPresent(sessionId ->
                    sessionRepository.findById(sessionId).ifPresent(session -> {
                        if (session.getRevokedAt() == null) {
                            session.setRevokedAt(LocalDateTime.now());
                            sessionRepository.save(session);
                        }
                    }));
            SessionContextHolder.clear();
        }
        return new LogoutResponse(true);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> currentSessionId(SessionScope scope) {
        Optional<CurrentUser> current = SessionContextHolder.currentUser()
                .filter(user -> user.scope() == scope);
        return current.isPresent() ? SessionContextHolder.currentSessionId() : Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public SessionListResponse listSessions(SessionScope scope) {
        CurrentUser current = requireCurrent(scope);
        LocalDateTime now = LocalDateTime.now();
        List<Session> live = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(
                scope.name(), current.userId());
        String currentId = SessionContextHolder.currentSessionId().orElse(null);
        List<SessionDTO> rows = (live == null ? List.<Session>of() : live).stream()
                .filter(session -> session != null)
                .filter(session -> session.getExpiresAt() == null
                        || session.getExpiresAt().isAfter(now))
                .sorted(Comparator
                        .comparing((Session session) -> !session.getId().equals(currentId))
                        .thenComparing(Session::getLastUsedAt,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Session::getCreatedAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .map(session -> toDTO(session, currentId))
                .toList();
        return new SessionListResponse(rows, rows.size());
    }

    @Override
    @Transactional
    public RevokeSessionsResponse revokeSession(SessionScope scope, String sessionId) {
        CurrentUser current = requireCurrent(scope);
        if (sessionId == null || sessionId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "A session id is required.");
        }
        // Ownership is checked here, not trusted from the path: another user's
        // or another domain's session answers 404 without revealing existence.
        Session session = sessionRepository.findById(sessionId.trim())
                .filter(found -> scope.name().equals(found.getUserType()))
                .filter(found -> current.userId().equals(found.getUserId()))
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404,
                        "Session not found."));
        if (session.getRevokedAt() != null) {
            return new RevokeSessionsResponse(0, false);
        }
        session.setRevokedAt(LocalDateTime.now());
        sessionRepository.save(session);
        boolean currentRevoked = SessionContextHolder.currentSessionId()
                .map(id -> id.equals(session.getId()))
                .orElse(false);
        if (currentRevoked) {
            SessionContextHolder.clear();
        }
        return new RevokeSessionsResponse(1, currentRevoked);
    }

    @Override
    @Transactional
    public RevokeSessionsResponse revokeOtherSessions(SessionScope scope) {
        CurrentUser current = requireCurrent(scope);
        List<Session> live = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(
                scope.name(), current.userId());
        if (live == null || live.isEmpty()) {
            return new RevokeSessionsResponse(0, false);
        }
        String currentId = SessionContextHolder.currentSessionId().orElse(null);
        LocalDateTime now = LocalDateTime.now();
        int revoked = 0;
        for (Session session : live) {
            if (session == null || session.getRevokedAt() != null
                    || (currentId != null && currentId.equals(session.getId()))) {
                continue;
            }
            session.setRevokedAt(now);
            sessionRepository.save(session);
            revoked++;
        }
        return new RevokeSessionsResponse(revoked, false);
    }

    /** The caller's identity for this scope; 403 when the request is signed in elsewhere. */
    private static CurrentUser requireCurrent(SessionScope scope) {
        return SessionContextHolder.currentUser()
                .filter(user -> user.scope() == scope)
                .orElseThrow(() -> new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "You are not signed in to this session scope."));
    }

    private static SessionDTO toDTO(Session session, String currentId) {
        return new SessionDTO(
                session.getId(),
                session.getUserType(),
                session.getRole(),
                session.getIp(),
                session.getUserAgent(),
                session.getCreatedAt(),
                session.getLastUsedAt(),
                session.getExpiresAt(),
                session.getId() != null && session.getId().equals(currentId));
    }

    private TenantSessionResponse tenantPayload(CurrentUser user) {
        TenantSessionUser sessionUser = new TenantSessionUser(
                user.userId(), user.name(), user.email(), user.role(), user.status(),
                user.employeeId(), user.mustChangePassword(), user.emailVerified(),
                user.emailVerificationDelivered());
        List<String> permissions = user.permissions() == null ? List.of() : List.copyOf(user.permissions());
        TenantSessionInfo info = tenantSessionInfoService == null
                ? new TenantSessionInfo(SessionPayloads.tenantInfo(user.tenantId()), List.of())
                : tenantSessionInfoService.forTenant(user.tenantId());
        return new TenantSessionResponse(
                "tenant", sessionUser, info.info(), permissions, info.planModules());
    }

    private static PlatformSessionResponse platformPayload(CurrentUser user) {
        PlatformSessionUser sessionUser = new PlatformSessionUser(
                user.userId(), user.name(), user.email(), user.role(), user.mustChangePassword());
        return new PlatformSessionResponse("platform", sessionUser);
    }
}
