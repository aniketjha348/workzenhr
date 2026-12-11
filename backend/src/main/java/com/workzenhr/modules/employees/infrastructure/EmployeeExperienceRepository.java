package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeExperience;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the EmployeeExperience reads/writes (V15 profile section). */
@Repository
public interface EmployeeExperienceRepository extends JpaRepository<EmployeeExperience, String> {

    List<EmployeeExperience> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId, String employeeId);

    Optional<EmployeeExperience> findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(String id, String tenantId, String employeeId);
}
