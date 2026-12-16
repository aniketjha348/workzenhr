package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the Department reads/writes in {@code organization.repository.server.ts}. */
@Repository
public interface DepartmentRepository extends JpaRepository<Department, String> {

    List<Department> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<Department> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndNameAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(String tenantId, String name, String id);

    /** Delete guard (V15): a department with live child departments cannot be deleted. */
    boolean existsByTenantIdAndParentIdAndDeletedAtIsNull(String tenantId, String parentId);
}
