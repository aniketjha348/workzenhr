package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.util.List;

/**
 * Foundation read contract for the payroll-owned salary-structure history of
 * one employee, embedded by the employees-module detail response
 * (ArchUnit forbids the employees module from importing payroll).
 *
 * <p>Implemented by the payroll module's adapter (newest effective date
 * first); absent adapters or empty results yield an empty list — callers must
 * never fabricate history.
 */
public interface EmployeeSalaryHistoryPort {

    /** One salary-structure row (employee name is resolved by the caller). */
    record SalaryStructureFact(
            String id,
            String employeeId,
            BigDecimal basicMonthly,
            BigDecimal hraMonthly,
            BigDecimal otherAllowancesMonthly,
            BigDecimal variablePayMonthly,
            String effectiveFrom,
            String note,
            String createdAt) {
    }

    /**
     * Salary structures for one employee, newest {@code effectiveFrom} first.
     * Never {@code null}; empty when the employee has none.
     */
    List<SalaryStructureFact> salaryStructures(String tenantId, String employeeId);
}
