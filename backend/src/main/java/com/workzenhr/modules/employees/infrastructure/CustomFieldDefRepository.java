package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.CustomFieldDef;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the CustomFieldDef reads/writes (V24 definitions). */
@Repository
public interface CustomFieldDefRepository extends JpaRepository<CustomFieldDef, String> {

    /** All live definitions of a tenant+entity, display order. */
    List<CustomFieldDef> findByTenantIdAndEntityTypeAndDeletedAtIsNullOrderBySortOrderAscFieldKeyAsc(
            String tenantId, String entityType);

    /** Active live definitions of a tenant+entity (the employee-facing set). */
    List<CustomFieldDef> findByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrueOrderBySortOrderAscFieldKeyAsc(
            String tenantId, String entityType);

    Optional<CustomFieldDef> findByIdAndTenantIdAndEntityTypeAndDeletedAtIsNull(
            String id, String tenantId, String entityType);

    /** Live-key lookups: the partial unique index guards (tenant, entity, fieldKey). */
    Optional<CustomFieldDef> findByTenantIdAndEntityTypeAndFieldKeyAndDeletedAtIsNull(
            String tenantId, String entityType, String fieldKey);

    boolean existsByTenantIdAndEntityTypeAndFieldKeyAndDeletedAtIsNull(
            String tenantId, String entityType, String fieldKey);

    /** Live active definitions of a tenant+entity (plan-tier quota, round 3). */
    long countByTenantIdAndEntityTypeAndDeletedAtIsNullAndActiveTrue(
            String tenantId, String entityType);
}
