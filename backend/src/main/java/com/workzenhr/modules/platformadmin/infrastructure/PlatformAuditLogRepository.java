package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Spring Data port of {@code platform-audit-log.repository.server.ts}. */
public interface PlatformAuditLogRepository extends JpaRepository<PlatformAuditLog, String> {

    Page<PlatformAuditLog> findAllByActorEmailContainingIgnoreCase(String actorEmail, Pageable pageable);

    List<PlatformAuditLog> findTop8ByOrderByCreatedAtDesc();

    List<PlatformAuditLog> findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc(String entityType, String entityId);

    /**
     * TS list query: contains-search over summary/action plus contains-filter
     * on actor email, newest first (sort supplied via {@link Pageable}).
     * Callers pass pre-wrapped {@code %term%} patterns ("%" matches all).
     */
    @Query("select a from PlatformAuditLog a where "
            + "(lower(a.summary) like lower(cast(:searchPattern as string)) or lower(a.action) like lower(cast(:searchPattern as string))) "
            + "and lower(a.actorEmail) like lower(cast(:actorPattern as string))")
    Page<PlatformAuditLog> findBySearchAndActorPattern(
            @Param("searchPattern") String searchPattern,
            @Param("actorPattern") String actorPattern,
            Pageable pageable);
}
