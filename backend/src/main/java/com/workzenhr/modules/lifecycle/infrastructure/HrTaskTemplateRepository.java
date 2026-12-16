package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Port of {@code repositories/template.repository.server.ts}. */
public interface HrTaskTemplateRepository extends JpaRepository<HrTaskTemplate, String> {

    /** listTemplates: kind, category, title order (soft-deleted excluded). */
    List<HrTaskTemplate> findByTenantIdAndDeletedAtIsNullOrderByKindAscCategoryAscTitleAsc(String tenantId);

    Optional<HrTaskTemplate> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Duplicate-title guard for template create/rename (tenant + kind + title). */
    Optional<HrTaskTemplate> findFirstByTenantIdAndKindAndTitleAndDeletedAtIsNull(
            String tenantId, String kind, String title);

    /** Active templates used to generate the EXIT checklist on initiation. */
    List<HrTaskTemplate> findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
            String tenantId, String kind);
}
