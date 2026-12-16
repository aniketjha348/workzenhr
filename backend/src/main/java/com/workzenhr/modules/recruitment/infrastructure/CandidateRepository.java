package com.workzenhr.modules.recruitment.infrastructure;

import com.workzenhr.modules.recruitment.domain.Candidate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Port of {@code repositories/candidate.repository.server.ts}. Note the TS list query does a
 * case-sensitive substring search over name/email/phone; {@code like} below preserves that
 * (Postgres behaviours differ from {@code Prisma contains} only for collation — see docs Risks).
 */
public interface CandidateRepository extends JpaRepository<Candidate, String> {

    Optional<Candidate> findByIdAndTenantId(String id, String tenantId);

    /** Duplicate guard: unique {@code (tenantId, jobOpeningId, email)}; emails are lower-cased by the service. */
    Optional<Candidate> findByTenantIdAndJobOpeningIdAndEmail(String tenantId, String jobOpeningId, String email);

    boolean existsByTenantIdAndJobOpeningIdAndEmail(String tenantId, String jobOpeningId, String email);

    /**
     * Tenant list mirroring the TS {@code where} builder: optional job/stage filters plus an
     * OR-substring search. A {@code null} {@code search} disables the search branch.
     */
    @Query(
            value =
                    "select c from Candidate c where c.tenantId = :tenantId "
                            + "and (:jobOpeningId is null or c.jobOpeningId = :jobOpeningId) "
                            + "and (:stage is null or c.stage = :stage) "
                            + "and (:search is null or c.name like concat('%', cast(:search as string), '%') "
                            + "or c.email like concat('%', cast(:search as string), '%') "
                            + "or c.phone like concat('%', cast(:search as string), '%')) "
                            + "order by c.appliedAt desc",
            countQuery =
                    "select count(c) from Candidate c where c.tenantId = :tenantId "
                            + "and (:jobOpeningId is null or c.jobOpeningId = :jobOpeningId) "
                            + "and (:stage is null or c.stage = :stage) "
                            + "and (:search is null or c.name like concat('%', cast(:search as string), '%') "
                            + "or c.email like concat('%', cast(:search as string), '%') "
                            + "or c.phone like concat('%', cast(:search as string), '%'))")
    Page<Candidate> searchByTenant(
            @Param("tenantId") String tenantId,
            @Param("jobOpeningId") String jobOpeningId,
            @Param("stage") String stage,
            @Param("search") String search,
            Pageable pageable);

    /**
     * Per-stage candidate counts for a batch of jobs (job-list payload). Tuple is
     * {@code (jobOpeningId, stage, count)}. Caller must guard an empty id list like the TS code.
     */
    @Query(
            "select c.jobOpeningId, c.stage, count(c) from Candidate c "
                    + "where c.tenantId = :tenantId and c.jobOpeningId in :jobIds "
                    + "group by c.jobOpeningId, c.stage")
    List<Object[]> groupCandidateCountsByJob(@Param("tenantId") String tenantId, @Param("jobIds") Collection<String> jobIds);

    /** Funnel counts. Tuple is {@code (stage, count)}. */
    @Query("select c.stage, count(c) from Candidate c where c.tenantId = :tenantId group by c.stage")
    List<Object[]> groupCandidateCountsByStage(@Param("tenantId") String tenantId);

    long countByTenantIdAndStage(String tenantId, String stage);

    long countByTenantIdAndStageIn(String tenantId, Collection<String> stages);

    /** HIRED rows for time-to-hire maths; the impl reads {@code appliedAt}/{@code hiredAt}/{@code updatedAt}. */
    List<Candidate> findByTenantIdAndStage(String tenantId, String stage);
}
