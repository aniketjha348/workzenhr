package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeSkill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the EmployeeSkill reads/writes (V15 profile section). */
@Repository
public interface EmployeeSkillRepository extends JpaRepository<EmployeeSkill, String> {

    List<EmployeeSkill> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId, String employeeId);

    Optional<EmployeeSkill> findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(String id, String tenantId, String employeeId);
}
