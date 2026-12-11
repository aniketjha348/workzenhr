package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;

public interface FbpPlanComponentRepository extends JpaRepository<FbpPlanComponent, String> {

    List<FbpPlanComponent> findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(String tenantId, String planId);
    void deleteByTenantIdAndPlanId(String tenantId, String planId);
}
