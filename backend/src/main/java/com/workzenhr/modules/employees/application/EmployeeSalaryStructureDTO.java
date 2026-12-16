package com.workzenhr.modules.employees.application;

import java.math.BigDecimal;

/**
 * Employees-local summary of the payroll-owned SalaryStructureDTO as embedded
 * by getEmployeeDetail (salary-permitted callers only; empty otherwise).
 */
public record EmployeeSalaryStructureDTO(
        String id,
        String employeeId,
        String employeeName,
        BigDecimal basicMonthly,
        BigDecimal hraMonthly,
        BigDecimal otherAllowancesMonthly,
        BigDecimal variablePayMonthly,
        String effectiveFrom,
        String note,
        String createdAt) {
}
