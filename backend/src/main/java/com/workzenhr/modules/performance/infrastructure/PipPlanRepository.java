package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.PipPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Tenant-scoped PIP reads for the performance module (V65). */
public interface PipPlanRepository extends JpaRepository<PipPlan, String> {

    Optional<PipPlan> findByIdAndTenantId(String id, String tenantId);

    List<PipPlan> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<PipPlan> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId);

    List<PipPlan> findByTenantIdAndManagerEmployeeIdOrderByCreatedAtDesc(String tenantId, String managerEmployeeId);
}
