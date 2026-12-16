package com.workzenhr.modules.recruitment.infrastructure;

import com.workzenhr.modules.recruitment.domain.Interview;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Port of {@code repositories/interview.repository.server.ts}. The TS {@code upcoming} flag flips
 * ordering to ascending and adds {@code scheduledAt >= now}; both variants are spelled out here
 * because derived ordering cannot be parameterised.
 */
public interface InterviewRepository extends JpaRepository<Interview, String> {

    Optional<Interview> findByIdAndTenantId(String id, String tenantId);

    Page<Interview> findAllByTenantIdOrderByScheduledAtDesc(String tenantId, Pageable pageable);

    Page<Interview> findAllByTenantIdOrderByScheduledAtAsc(String tenantId, Pageable pageable);

    Page<Interview> findAllByTenantIdAndCandidateIdOrderByScheduledAtDesc(
            String tenantId, String candidateId, Pageable pageable);

    Page<Interview> findAllByTenantIdAndCandidateIdOrderByScheduledAtAsc(
            String tenantId, String candidateId, Pageable pageable);

    Page<Interview> findAllByTenantIdAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
            String tenantId, Instant from, Pageable pageable);

    Page<Interview> findAllByTenantIdAndCandidateIdAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
            String tenantId, String candidateId, Instant from, Pageable pageable);

    /** Analytics week window is half-open {@code [start, end)}. */
    long countByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
            String tenantId, Instant start, Instant end);
}
