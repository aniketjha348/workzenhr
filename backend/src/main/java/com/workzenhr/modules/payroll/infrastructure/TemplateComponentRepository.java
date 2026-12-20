package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.workzenhr.modules.payroll.domain.TemplateComponent;

public interface TemplateComponentRepository extends JpaRepository<TemplateComponent, String> {

    List<TemplateComponent> findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(String tenantId, String templateId);
    void deleteByTenantIdAndTemplateId(String tenantId, String templateId);

    /** Live template lines (excluding soft-deleted templates) referencing one component. */
    @Query("select count(l) from TemplateComponent l, SalaryTemplate t "
            + "where l.templateId = t.id and l.tenantId = :tenantId and t.tenantId = :tenantId "
            + "and l.componentId = :componentId and l.deletedAt is null and t.deletedAt is null")
    long countLiveTemplateReferences(@Param("tenantId") String tenantId,
                                     @Param("componentId") String componentId);
}
