package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.EmployeeFbpProof;

public interface EmployeeFbpProofRepository extends JpaRepository<EmployeeFbpProof, String> {

    Optional<EmployeeFbpProof> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);

    List<EmployeeFbpProof> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescComponentIdAsc(
            String tenantId, String employeeId);

    List<EmployeeFbpProof> findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByComponentIdAsc(
            String tenantId, String employeeId, String financialYear);

    List<EmployeeFbpProof> findByTenantIdAndDeletedAtIsNullOrderByEmployeeIdAscFinancialYearDescComponentIdAsc(
            String tenantId);

    /** Upsert lookup including soft-deleted rows, so a deleted proof resurrects on resubmit. */
    Optional<EmployeeFbpProof> findByTenantIdAndEmployeeIdAndComponentIdAndFinancialYear(
            String tenantId, String employeeId, String componentId, String financialYear);
}
