package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.AppraisalTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Tenant-scoped appraisal template reads for the cycle engine (V65). */
public interface AppraisalTemplateRepository extends JpaRepository<AppraisalTemplate, String> {

    Optional<AppraisalTemplate> findByIdAndTenantId(String id, String tenantId);

    List<AppraisalTemplate> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<AppraisalTemplate> findByTenantIdAndStatusOrderByCreatedAtDesc(String tenantId, String status);
}
