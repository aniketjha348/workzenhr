package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;

public interface SalaryTemplateRepository extends JpaRepository<SalaryTemplate, String> {

    List<SalaryTemplate> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);
    Optional<SalaryTemplate> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
    Optional<SalaryTemplate> findFirstByTenantIdAndIsDefaultTrueAndDeletedAtIsNull(String tenantId);
}
