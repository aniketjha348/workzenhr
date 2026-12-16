package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.TemplateComponent;

public interface TemplateComponentRepository extends JpaRepository<TemplateComponent, String> {

    List<TemplateComponent> findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(String tenantId, String templateId);
    void deleteByTenantIdAndTemplateId(String tenantId, String templateId);
}
