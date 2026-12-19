package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeProfileChangeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data repository for ESS profile change requests (issue #108). */
@Repository
public interface EmployeeProfileChangeRequestRepository
        extends JpaRepository<EmployeeProfileChangeRequest, String> {

    List<EmployeeProfileChangeRequest> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
            String tenantId, String employeeId);

    List<EmployeeProfileChangeRequest> findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String employeeId, String status);

    List<EmployeeProfileChangeRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String status);

    Optional<EmployeeProfileChangeRequest> findByIdAndTenantIdAndEmployeeId(
            String id, String tenantId, String employeeId);

    Optional<EmployeeProfileChangeRequest> findByIdAndTenantId(String id, String tenantId);
}
