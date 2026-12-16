package com.workzenhr.modules.payroll.infrastructure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;

public interface EmployeeLoanRepository extends JpaRepository<EmployeeLoan, String> {

    Page<EmployeeLoan> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);
    Page<EmployeeLoan> findByTenantIdAndStatusOrderByCreatedAtDesc(String tenantId, String status, Pageable pageable);
    Page<EmployeeLoan> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId, Pageable pageable);
    Optional<EmployeeLoan> findByTenantIdAndId(String tenantId, String id);

    /**
     * Outstanding principal on active ({@code APPROVED}) loans for one
     * employee — the amount recoverable at full-and-final settlement.
     * Pending, cancelled and closed loans contribute nothing.
     */
    @Query("select coalesce(sum(l.outstandingPrincipal), 0) from EmployeeLoan l "
            + "where l.tenantId = :tenantId and l.employeeId = :employeeId and l.status = 'APPROVED'")
    BigDecimal sumOutstandingApprovedByEmployee(
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId);
}
