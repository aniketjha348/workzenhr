package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.CustomFieldValue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the CustomFieldValue reads/writes (V24 values). */
@Repository
public interface CustomFieldValueRepository extends JpaRepository<CustomFieldValue, String> {

    List<CustomFieldValue> findByTenantIdAndEntityTypeAndEntityId(
            String tenantId, String entityType, String entityId);

    Optional<CustomFieldValue> findByTenantIdAndEntityTypeAndEntityIdAndFieldDefId(
            String tenantId, String entityType, String entityId, String fieldDefId);

    /**
     * Every value row of a tenant+entity (key rotation, round 3): the whole
     * tenant set is loaded and decrypted in memory before any write, so the
     * scan is bounded by the tenant's custom-field value count.
     */
    List<CustomFieldValue> findByTenantIdAndEntityType(String tenantId, String entityType);
}
