package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.PreboardingFieldReview;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Field reviews for a preboarding record (tenant-scoped, soft-deleted excluded). */
public interface PreboardingFieldReviewRepository extends JpaRepository<PreboardingFieldReview, String> {

    List<PreboardingFieldReview> findByTenantIdAndPreboardingIdAndDeletedAtIsNullOrderByCreatedAtAsc(
            String tenantId, String preboardingId);

    List<PreboardingFieldReview> findByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
            String tenantId, String preboardingId, String status);

    Optional<PreboardingFieldReview> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    long countByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
            String tenantId, String preboardingId, String status);
}
