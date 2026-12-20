package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.SalaryComponent;

public interface SalaryComponentRepository extends JpaRepository<SalaryComponent, String> {

    boolean existsByTenantId(String tenantId);
    List<SalaryComponent> findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(String tenantId);
    List<SalaryComponent> findByTenantIdAndCategoryAndDeletedAtIsNullOrderBySortOrderAsc(String tenantId, String category);
    Optional<SalaryComponent> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
}
