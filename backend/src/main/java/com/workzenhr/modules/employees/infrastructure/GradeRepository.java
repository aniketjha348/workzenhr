package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Grade;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the Grade reads/writes (organization kind {@code grades}). */
@Repository
public interface GradeRepository extends JpaRepository<Grade, String> {

    List<Grade> findByTenantIdAndDeletedAtIsNullOrderByLevelAscNameAsc(String tenantId);

    Optional<Grade> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(String tenantId, String name, String id);
}
