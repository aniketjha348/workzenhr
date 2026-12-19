package com.workzenhr.modules.recruitment.infrastructure;

import com.workzenhr.modules.recruitment.domain.JobRequisition;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Tenant-scoped requisition access (issue #112). */
public interface JobRequisitionRepository extends JpaRepository<JobRequisition, String> {

    List<JobRequisition> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<JobRequisition> findByIdAndTenantId(String id, String tenantId);
}
