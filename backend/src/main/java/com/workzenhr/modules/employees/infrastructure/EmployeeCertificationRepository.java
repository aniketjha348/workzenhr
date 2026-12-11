package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeCertification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of the EmployeeCertification reads/writes (V15 profile section). */
@Repository
public interface EmployeeCertificationRepository extends JpaRepository<EmployeeCertification, String> {

    List<EmployeeCertification> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId, String employeeId);

    Optional<EmployeeCertification> findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(String id, String tenantId, String employeeId);
}
