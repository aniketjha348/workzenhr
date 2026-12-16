package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Payroll-owned facts the full-and-final settlement needs. The lifecycle
 * module cannot read payroll tables (module boundary), so these two reads
 * live behind a foundation port with a payroll-owned adapter.
 */
public interface ExitPayrollPort {

    /**
     * Monthly salary base effective on {@code onDate}: the latest salary
     * structure (basic + HRA + other allowances + variable pay) whose
     * {@code effectiveFrom <= onDate}, or empty when the employee has none.
     */
    Optional<BigDecimal> salaryBase(String tenantId, String employeeId, String onDate);

    /**
     * PAY-N04 double-pay guard: true when an APPROVED/PAID payslip already
     * exists for the employee's last-working month.
     */
    boolean hasPayslipForMonth(String tenantId, String employeeId, int year, int month);
}
