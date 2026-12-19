package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Port of the access-log queries in {@code document.repository.server.ts} (latest rows first; TS caps at 50 via Pageable). */
public interface DocumentAccessLogRepository extends JpaRepository<DocumentAccessLog, String> {

    List<DocumentAccessLog> findByTenantIdAndDocumentIdOrderByCreatedAtDesc(
            String tenantId, String documentId, Pageable pageable);

    /**
     * HR-admin "who viewed what" register (issue #116): tenant-wide trail with
     * optional document / action / actor-email filters. The append-only table
     * is the compliance record, so this is read-only.
     */
    @Query(
            value = """
                    select l
                    from DocumentAccessLog l
                    where l.tenantId = :tenantId
                      and (:documentId is null or l.documentId = :documentId)
                      and (:action is null or l.action = :action)
                      and (:actorLower is null or locate(:actorLower, lower(coalesce(l.actorEmail, ''))) > 0)
                    order by l.createdAt desc
                    """,
            countQuery = """
                    select count(l)
                    from DocumentAccessLog l
                    where l.tenantId = :tenantId
                      and (:documentId is null or l.documentId = :documentId)
                      and (:action is null or l.action = :action)
                      and (:actorLower is null or locate(:actorLower, lower(coalesce(l.actorEmail, ''))) > 0)
                    """)
    Page<DocumentAccessLog> searchTenantLogs(
            @Param("tenantId") String tenantId,
            @Param("documentId") String documentId,
            @Param("action") String action,
            @Param("actorLower") String actorLower,
            Pageable pageable);
}
