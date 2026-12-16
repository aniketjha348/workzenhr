package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.domain.Session;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Session revocation formerly inline in {@code TenantServiceImpl}: revoke every
 * live tenant session of a workspace, or every live session of one user.
 *
 * <p>Plain package-private helper, no Spring proxy / no {@code @Transactional}:
 * invoked from the facade's transactional suspend/delete/reset methods, so the
 * {@code saveAll} calls still participate in the caller's transaction.
 */
final class TenantSessionRevoker {

    private final SessionRepository sessionRepository;

    TenantSessionRevoker(SessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    /** Revokes every live tenant session of the workspace (TS {@code revokeTenantSessions}). */
    long revokeTenantSessions(String tenantId) {
        List<Session> sessions = sessionRepository.findAll();
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        List<Session> live = sessions.stream()
                .filter(session -> "TENANT".equals(session.getUserType()))
                .filter(session -> tenantId.equals(session.getTenantId()))
                .filter(session -> session.getRevokedAt() == null)
                .toList();
        live.forEach(session -> session.setRevokedAt(now));
        if (!live.isEmpty()) {
            sessionRepository.saveAll(live);
        }
        return live.size();
    }

    long revokeUserSessions(String userType, String userId) {
        List<Session> sessions = sessionRepository.findByUserTypeAndUserIdAndRevokedAtIsNull(userType, userId);
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        sessions.forEach(session -> session.setRevokedAt(now));
        sessionRepository.saveAll(sessions);
        return sessions.size();
    }
}
