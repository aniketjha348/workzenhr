package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.domain.Session;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Stateful, revocable session rows. Mirrors {@code session-lifecycle.server.ts}:
 * a session loads only while unrevoked and of the expected {@code userType},
 * and password change revokes every other live session of the same user.
 */
public interface SessionRepository extends JpaRepository<Session, String> {

    /** Live session by id (revoked rows excluded), as in {@code loadSession}. */
    Optional<Session> findByIdAndRevokedAtIsNull(String id);

    /** Live session by id within one authorization domain, as in {@code loadSession(scope)}. */
    Optional<Session> findByIdAndUserTypeAndRevokedAtIsNull(String id, String userType);

    /** All live sessions of one user in one domain (password-change revocation sweep). */
    List<Session> findByUserTypeAndUserIdAndRevokedAtIsNull(String userType, String userId);

    /** All live sessions of one tenant in one domain (tenant suspend/delete revocation sweep). */
    List<Session> findByUserTypeAndTenantIdAndRevokedAtIsNull(String userType, String tenantId);

    /** Live session count for the platform monitoring dashboard (index-friendly count, no full scan). */
    long countByRevokedAtIsNullAndExpiresAtAfter(LocalDateTime now);

    /** Live session by stored token hash (opaque-token lookup for the auth filter). */
    Optional<Session> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    /**
     * Retention sweep (daily-ops job): drops sessions that expired before the
     * cutoff. A dead row can never authenticate again, so keeping it only
     * grows the table; the retention window leaves a short debugging tail.
     */
    @Modifying(clearAutomatically = true)
    @Query("delete from Session s where s.expiresAt is not null and s.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);

    /** Retention sweep for explicitly revoked sessions (logout/password change/exit). */
    @Modifying(clearAutomatically = true)
    @Query("delete from Session s where s.revokedAt is not null and s.revokedAt < :cutoff")
    int deleteRevokedBefore(@Param("cutoff") LocalDateTime cutoff);
}
