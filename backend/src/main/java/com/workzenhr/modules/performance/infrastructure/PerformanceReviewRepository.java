package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.PerformanceReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Port of {@code repositories/review.repository.server.ts}. */
public interface PerformanceReviewRepository extends JpaRepository<PerformanceReview, String> {

    Optional<PerformanceReview> findByIdAndTenantId(String id, String tenantId);

    /** Duplicate-cycle guard: one review per employee per cycle. */
    Optional<PerformanceReview> findByTenantIdAndEmployeeIdAndCycleName(String tenantId, String employeeId,
                                                                        String cycleName);

    /** Overview cycle rollups: every review in the tenant (service aggregates). */
    List<PerformanceReview> findAllByTenantId(String tenantId);

    /** Overview "my reviews": only submitted/acknowledged reviews about the caller. */
    List<PerformanceReview> findByTenantIdAndEmployeeIdAndStatusInOrderByCreatedAtDesc(
            String tenantId, String employeeId, Collection<String> statuses);

    Page<PerformanceReview> findByTenantId(String tenantId, Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleName(String tenantId, String cycleName, Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndStatus(String tenantId, String status, Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleNameAndStatus(String tenantId, String cycleName, String status,
                                                                Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndStatusIn(String tenantId, Collection<String> statuses,
                                                      Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleNameAndStatusIn(String tenantId, String cycleName,
                                                                  Collection<String> statuses, Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndEmployeeIdAndStatus(String tenantId, String employeeId, String status,
                                                                 Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleNameAndEmployeeIdAndStatus(String tenantId, String cycleName,
                                                                             String employeeId, String status,
                                                                             Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndEmployeeIdAndStatusIn(String tenantId, String employeeId,
                                                                   Collection<String> statuses, Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleNameAndEmployeeIdAndStatusIn(String tenantId, String cycleName,
                                                                               String employeeId,
                                                                               Collection<String> statuses,
                                                                               Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndReviewerIdAndStatus(String tenantId, String reviewerId, String status,
                                                                 Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleNameAndReviewerIdAndStatus(String tenantId, String cycleName,
                                                                             String reviewerId, String status,
                                                                             Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndReviewerIdAndStatusIn(String tenantId, String reviewerId,
                                                                   Collection<String> statuses, Pageable pageable);

    Page<PerformanceReview> findByTenantIdAndCycleNameAndReviewerIdAndStatusIn(String tenantId, String cycleName,
                                                                               String reviewerId,
                                                                               Collection<String> statuses,
                                                                               Pageable pageable);
}
