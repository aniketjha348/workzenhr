package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.workzenhr.modules.payroll.domain.FbpPlanComponent;

public interface FbpPlanComponentRepository extends JpaRepository<FbpPlanComponent, String> {

    List<FbpPlanComponent> findByTenantIdAndPlanIdAndDeletedAtIsNullOrderBySortOrderAsc(String tenantId, String planId);
    void deleteByTenantIdAndPlanId(String tenantId, String planId);

    /** Live FBP plan heads (excluding soft-deleted plans) referencing one component. */
    @Query("select count(c) from FbpPlanComponent c, FbpPlan p "
            + "where c.planId = p.id and c.tenantId = :tenantId and p.tenantId = :tenantId "
            + "and c.componentId = :componentId and c.deletedAt is null and p.deletedAt is null")
    long countLivePlanReferences(@Param("tenantId") String tenantId,
                                 @Param("componentId") String componentId);
}
