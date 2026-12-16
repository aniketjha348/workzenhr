package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;

public interface EmployeeLoanRepository extends JpaRepository<EmployeeLoan, String> {

    Page<EmployeeLoan> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);
    Page<EmployeeLoan> findByTenantIdAndStatusOrderByCreatedAtDesc(String tenantId, String status, Pageable pageable);
    Page<EmployeeLoan> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId, Pageable pageable);
    Optional<EmployeeLoan> findByTenantIdAndId(String tenantId, String id);
}
