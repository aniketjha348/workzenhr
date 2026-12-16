package com.workzenhr.modules.recruitment.infrastructure;

import com.workzenhr.modules.recruitment.domain.JobOpening;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Port of {@code repositories/job.repository.server.ts}. All tenant-scoped access goes through
 * explicit {@code tenantId} predicates (the TS layer relied on Prisma {@code where} clauses plus
 * RLS; the Java service implementation must never call unscoped {@code findById} for tenant data).
 */
public interface JobOpeningRepository extends JpaRepository<JobOpening, String> {

    Optional<JobOpening> findByIdAndTenantId(String id, String tenantId);

    /** Public-careers apply/lookup: only an OPEN role of that tenant is visible. */
    Optional<JobOpening> findByIdAndTenantIdAndStatus(String id, String tenantId, String status);

    Page<JobOpening> findAllByTenantIdOrderByPostedAtDesc(String tenantId, Pageable pageable);

    Page<JobOpening> findAllByTenantIdAndStatusOrderByPostedAtDesc(
            String tenantId, String status, Pageable pageable);

    /** Public listing caps at the 200 most recent OPEN roles (impl passes {@code PageRequest.of(0, 200)}). */
    List<JobOpening> findAllByTenantIdAndStatusOrderByPostedAtDesc(String tenantId, String status);

    long countByTenantIdAndStatus(String tenantId, String status);

    /**
     * Open jobs grouped by (scalar) department id for analytics. Tuple is
     * {@code (departmentId, count)}; {@code departmentId} may be {@code null} ("Unassigned").
     * Resolving ids to department names is a cross-module (organization) lookup — see docs.
     */
    @Query(
            "select j.departmentId, count(j) from JobOpening j "
                    + "where j.tenantId = :tenantId and j.status = 'OPEN' group by j.departmentId")
    List<Object[]> countOpenJobsByDepartmentId(@Param("tenantId") String tenantId);
}
