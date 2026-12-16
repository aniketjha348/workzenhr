package com.workzenhr.modules.settings.infrastructure;

import com.workzenhr.modules.settings.domain.TenantAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant audit-log viewer queries. The caller supplies the sort
 * ({@code createdAt} desc, newest first — matching the TS
 * {@code orderBy: { createdAt: "desc" }}) through the {@link Pageable};
 * {@code findByTenantId} returns the same {@code Page} total the TS
 * {@code findMany} + {@code count} pair produced.
 */
public interface TenantAuditLogRepository extends JpaRepository<TenantAuditLog, String> {

    Page<TenantAuditLog> findByTenantId(String tenantId, Pageable pageable);

    /**
     * Case-insensitive substring search over summary / action / actorEmail —
     * the TS {@code OR [{ summary: { contains, mode: "insensitive" }}, ...]}.
     */
    @Query(
            """
            select a from TenantAuditLog a
            where a.tenantId = :tenantId
              and (
                lower(a.summary) like lower(concat('%', cast(:search as string), '%'))
                or lower(a.action) like lower(concat('%', cast(:search as string), '%'))
                or lower(a.actorEmail) like lower(concat('%', cast(:search as string), '%'))
              )
            """)
    Page<TenantAuditLog> searchByTenantId(
            @Param("tenantId") String tenantId, @Param("search") String search, Pageable pageable);
}
