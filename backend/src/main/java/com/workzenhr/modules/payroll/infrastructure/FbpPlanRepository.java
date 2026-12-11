package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.FbpPlan;

public interface FbpPlanRepository extends JpaRepository<FbpPlan, String> {

    List<FbpPlan> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);
    Optional<FbpPlan> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
}
