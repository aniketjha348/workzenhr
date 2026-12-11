package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.OfficeLocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the OfficeLocation reads/writes in {@code organization.repository.server.ts}. */
@Repository
public interface OfficeLocationRepository extends JpaRepository<OfficeLocation, String> {

    List<OfficeLocation> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<OfficeLocation> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndNameAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(String tenantId, String name, String id);
}
