package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped contractor payslip access (Wave R4; V22, uniqueness reworked
 * in V25). The (tenant, contractor, RUN) existence query is the
 * service-level idempotency guard behind V25's run-scoped partial unique
 * index: {@code generatePayslipsForRun} skips a contractor only when a
 * payslip already exists for that run, so a second run for the same period
 * (OFF_CYCLE/BONUS/FINAL_SETTLEMENT) still generates.
 * {@code deleteByTenantIdAndPayrollRunId} is the recalculate hook the
 * computeRun integrator calls before regenerating a run's payslips.
 */
public interface PayrollContractorPayslipRepository extends JpaRepository<PayrollContractorPayslip, String> {

    /** Per-run idempotency probe (V25): exactly-once per (tenant, contractor, run). */
    boolean existsByTenantIdAndContractorIdAndPayrollRunId(
            String tenantId, String contractorId, String payrollRunId);

    /**
     * Period existence probe kept for the run-less shape (V25 partial unique
     * index {@code WHERE payroll_run_id IS NULL} mirrors this guard for
     * run-less rows). Generation no longer uses it — per-run is the guard.
     */
    boolean existsByTenantIdAndContractorIdAndPeriodYearAndPeriodMonth(
            String tenantId, String contractorId, Integer periodYear, Integer periodMonth);

    List<PayrollContractorPayslip> findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
            String tenantId, String contractorId);

    List<PayrollContractorPayslip> findByTenantIdAndContractorIdAndPeriodYearAndPeriodMonthOrderByPeriodYearDescPeriodMonthDesc(
            String tenantId, String contractorId, Integer periodYear, Integer periodMonth);

    List<PayrollContractorPayslip> findByTenantIdAndPayrollRunId(String tenantId, String payrollRunId);

    List<PayrollContractorPayslip> findByTenantIdAndPayrollRunIdOrderByPeriodYearDescPeriodMonthDescContractorIdAsc(
            String tenantId, String payrollRunId);

    long countByTenantIdAndPayrollRunId(String tenantId, String payrollRunId);

    /**
     * One FY-quarter's payslips for the 26Q summary (V30): every generated
     * contractor payslip whose calendar period falls in the quarter — the
     * caller passes the quarter's (year, months) after mapping through the
     * financial-year calculator. Tenant-scoped like every query here.
     */
    List<PayrollContractorPayslip> findByTenantIdAndPeriodYearAndPeriodMonthIn(
            String tenantId, Integer periodYear, List<Integer> periodMonths);

    /** Recalculate/reverse hook: removes one run's payslips (caller owns the transaction). */
    void deleteByTenantIdAndPayrollRunId(String tenantId, String payrollRunId);
}
