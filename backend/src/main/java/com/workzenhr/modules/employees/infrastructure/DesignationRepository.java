package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Designation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the Designation reads/writes in {@code organization.repository.server.ts}. */
@Repository
public interface DesignationRepository extends JpaRepository<Designation, String> {

    List<Designation> findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(String tenantId);

    Optional<Designation> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndTitleAndDeletedAtIsNull(String tenantId, String title);

    boolean existsByTenantIdAndTitleIgnoreCaseAndDeletedAtIsNull(String tenantId, String title);

    boolean existsByTenantIdAndTitleIgnoreCaseAndIdNotAndDeletedAtIsNull(String tenantId, String title, String id);

    /** Grade delete guard (V15): designations still pointing at the grade. */
    long countByTenantIdAndGradeIdAndDeletedAtIsNull(String tenantId, String gradeId);
}
