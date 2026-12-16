package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.EmployeeFbpAllocation;

public interface EmployeeFbpAllocationRepository extends JpaRepository<EmployeeFbpAllocation, String> {

    List<EmployeeFbpAllocation> findByTenantIdAndPlanIdAndDeletedAtIsNullOrderByEmployeeIdAscComponentIdAsc(
            String tenantId, String planId);

    List<EmployeeFbpAllocation> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByFinancialYearDescPlanIdAscComponentIdAsc(
            String tenantId, String employeeId);

    /** Wave U1: one employee's live allocations for ONE financial year (arrears revised-side FBP). */
    List<EmployeeFbpAllocation> findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByPlanIdAscComponentIdAsc(
            String tenantId, String employeeId, String financialYear);

    /** Upsert lookup including soft-deleted rows, so a deleted choice resurrects on re-submit. */
    Optional<EmployeeFbpAllocation> findByTenantIdAndEmployeeIdAndPlanIdAndComponentIdAndFinancialYear(
            String tenantId, String employeeId, String planId, String componentId, String financialYear);

    Optional<EmployeeFbpAllocation> findByTenantIdAndPlanIdAndIdAndDeletedAtIsNull(
            String tenantId, String planId, String id);
}
