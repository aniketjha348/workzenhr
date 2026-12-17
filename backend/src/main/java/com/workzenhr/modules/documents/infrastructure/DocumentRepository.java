package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.Document;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped document persistence. List predicates are applied before
 * pagination so page contents and totals describe the same visible result set.
 */
public interface DocumentRepository extends JpaRepository<Document, String> {

    Optional<Document> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /**
     * Employee-owned document history lookup. Kept as a dedicated
     * tenant-scoped query for the employees adapter; the register itself
     * uses {@link #findVisibleByFilters} so visibility filters are applied
     * before pagination.
     */
    Page<Document> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            String tenantId, String employeeId, Pageable pageable);

    @Query(
            value = """
                    select d
                    from Document d
                    where d.tenantId = :tenantId
                      and d.deletedAt is null
                      and (:category is null or d.category = :category)
                      and (:employeeIdFilter is null or d.employeeId = :employeeIdFilter)
                      and (:searchLower is null or locate(:searchLower, lower(d.name)) > 0)
                      and (:expiringOnly = false
                           or (d.expiresAt is not null and d.expiresAt <= :expiringThrough))
                      and (
                           (:actorEmployeeId is not null and d.employeeId = :actorEmployeeId)
                           or d.visibility = 'ALL'
                           or (:canSeeHr = true and d.visibility = 'HR')
                           or (:canSeePayroll = true and d.visibility = 'PAYROLL')
                           or (:canSeeManagers = true and d.visibility = 'MANAGERS')
                      )
                    order by d.createdAt desc
                    """,
            countQuery = """
                    select count(d)
                    from Document d
                    where d.tenantId = :tenantId
                      and d.deletedAt is null
                      and (:category is null or d.category = :category)
                      and (:employeeIdFilter is null or d.employeeId = :employeeIdFilter)
                      and (:searchLower is null or locate(:searchLower, lower(d.name)) > 0)
                      and (:expiringOnly = false
                           or (d.expiresAt is not null and d.expiresAt <= :expiringThrough))
                      and (
                           (:actorEmployeeId is not null and d.employeeId = :actorEmployeeId)
                           or d.visibility = 'ALL'
                           or (:canSeeHr = true and d.visibility = 'HR')
                           or (:canSeePayroll = true and d.visibility = 'PAYROLL')
                           or (:canSeeManagers = true and d.visibility = 'MANAGERS')
                      )
                    """)
    Page<Document> findVisibleByFilters(
            @Param("tenantId") String tenantId,
            @Param("category") String category,
            @Param("employeeIdFilter") String employeeIdFilter,
            @Param("searchLower") String searchLower,
            @Param("actorEmployeeId") String actorEmployeeId,
            @Param("expiringOnly") boolean expiringOnly,
            @Param("canSeeHr") boolean canSeeHr,
            @Param("canSeePayroll") boolean canSeePayroll,
            @Param("canSeeManagers") boolean canSeeManagers,
            @Param("expiringThrough") String expiringThrough,
            Pageable pageable);
}
