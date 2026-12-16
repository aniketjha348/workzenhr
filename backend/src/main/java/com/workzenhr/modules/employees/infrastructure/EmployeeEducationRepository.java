package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeEducation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the EmployeeEducation reads/writes (V15 profile section). */
@Repository
public interface EmployeeEducationRepository extends JpaRepository<EmployeeEducation, String> {

    List<EmployeeEducation> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId, String employeeId);

    Optional<EmployeeEducation> findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(String id, String tenantId, String employeeId);
}
