package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.workzenhr.modules.payroll.domain.Payslip;

public interface PayslipRepository extends JpaRepository<Payslip, String> {

    List<Payslip> findByTenantIdAndPayrollRunId(String tenantId, String payrollRunId);
    /** Batch YTD preload: all payslips of the given (earlier PAID) runs for one tenant. */
    List<Payslip> findByTenantIdAndPayrollRunIdIn(String tenantId, java.util.Collection<String> payrollRunIds);
    Page<Payslip> findByTenantIdAndPayrollRunId(String tenantId, String payrollRunId, Pageable pageable);
    Page<Payslip> findByTenantIdAndPayrollRunIdAndEmployeeId(String tenantId, String payrollRunId, String employeeId, Pageable pageable);
    Page<Payslip> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId, Pageable pageable);
    Page<Payslip> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);
    // Final fix wave: non-run list uses Pageable-with-sort finders (no OrderBy in
    // the name, like the T15 run-branch finders) so the caller-passed
    // createdAt DESC + id ASC sort is the ORDER BY — the id tiebreak keeps
    // createdAt ties stable across page boundaries.
    Page<Payslip> findByTenantIdAndEmployeeId(String tenantId, String employeeId, Pageable pageable);
    Page<Payslip> findByTenantId(String tenantId, Pageable pageable);
    Optional<Payslip> findByTenantIdAndId(String tenantId, String id);
    Optional<Payslip> findByTenantIdAndPayrollRunIdAndEmployeeId(String tenantId, String payrollRunId, String employeeId);
    List<Payslip> findByTenantIdAndPayrollRunIdAndEmployeeIdIn(String tenantId, String payrollRunId, List<String> employeeIds);

    /**
     * PAY-N04 double-pay guard for full-and-final settlement: true when an
     * APPROVED or PAID run already paid the employee for that period (so F&F
     * must not pay the same month twice). Native because {@code Payslip} and
     * {@code PayrollRun} deliberately share no JPA association.
     */
    @Query(value = "select exists(select 1 from payroll_payslips p "
            + "join payroll_runs r on r.id = p.payroll_run_id "
            + "where p.tenant_id = :tenantId and p.employee_id = :employeeId "
            + "and r.period_year = :year and r.period_month = :month "
            + "and r.status in ('APPROVED', 'PAID'))", nativeQuery = true)
    boolean existsForApprovedRunMonth(@Param("tenantId") String tenantId,
                                      @Param("employeeId") String employeeId,
                                      @Param("year") int year,
                                      @Param("month") int month);

    /**
     * Converse PAY-N04 guard (Wave T2): true when a FINAL_SETTLEMENT run
     * already paid this employee for that period and the run is still live
     * (status NOT IN CANCELLED/REVERSED — a cancelled or reversed
     * settlement run pays nobody and must not block a lifecycle settle).
     * Native for the same reason as {@link #existsForApprovedRunMonth}:
     * {@code Payslip} and {@code PayrollRun} share no JPA association; the
     * run side is additionally tenant-joined so a run id can never leak
     * across tenants.
     */
    @Query(value = "select exists(select 1 from payroll_payslips p "
            + "join payroll_runs r on r.id = p.payroll_run_id and r.tenant_id = p.tenant_id "
            + "where p.tenant_id = :tenantId and p.employee_id = :employeeId "
            + "and r.run_type = 'FINAL_SETTLEMENT' "
            + "and r.status not in ('CANCELLED', 'REVERSED') "
            + "and r.period_year = :year and r.period_month = :month)", nativeQuery = true)
    boolean existsForSettlementRunMonth(@Param("tenantId") String tenantId,
                                        @Param("employeeId") String employeeId,
                                        @Param("year") int year,
                                        @Param("month") int month);
}
