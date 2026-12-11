package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;

public interface EmployeeTaxProfileRepository extends JpaRepository<EmployeeTaxProfile, String> {

    List<EmployeeTaxProfile> findByTenantIdAndFinancialYear(String tenantId, String financialYear);
    Optional<EmployeeTaxProfile> findByTenantIdAndEmployeeIdAndFinancialYear(String tenantId, String employeeId, String financialYear);
    List<EmployeeTaxProfile> findByTenantIdAndDeclarationStatus(String tenantId, String declarationStatus);
}
