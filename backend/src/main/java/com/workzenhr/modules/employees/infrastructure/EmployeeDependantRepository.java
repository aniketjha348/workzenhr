package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeDependant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the EmployeeDependant reads/writes (V15 profile section). */
@Repository
public interface EmployeeDependantRepository extends JpaRepository<EmployeeDependant, String> {

    List<EmployeeDependant> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId, String employeeId);

    Optional<EmployeeDependant> findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(String id, String tenantId, String employeeId);
}
