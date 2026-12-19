package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.ReviewCycle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Tenant-scoped review cycle reads for the cycle engine (V65). */
public interface ReviewCycleRepository extends JpaRepository<ReviewCycle, String> {

    Optional<ReviewCycle> findByIdAndTenantId(String id, String tenantId);

    List<ReviewCycle> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<ReviewCycle> findByTenantIdAndStatusOrderByCreatedAtDesc(String tenantId, String status);
}
