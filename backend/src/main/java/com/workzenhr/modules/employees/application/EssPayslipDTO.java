package com.workzenhr.modules.employees.application;

import java.math.BigDecimal;

/**
 * Employees-local summary of the payroll-owned PayslipDTO (latest 6 APPROVED/
 * PAID payslips for self). Money/day fields mirror the ess route mapping.
 */
public record EssPayslipDTO(
        String id,
        String payrollRunId,
        String runStatus,
        Integer periodMonth,
        Integer periodYear,
        String employeeId,
        String employeeName,
        String employeeCode,
        BigDecimal workingDays,
        BigDecimal paidDays,
        BigDecimal lopDays,
        BigDecimal basic,
        BigDecimal hra,
        BigDecimal allowances,
        BigDecimal variablePay,
        BigDecimal gross,
        BigDecimal pfEmployee,
        BigDecimal pfWages,
        BigDecimal epsWages,
        BigDecimal employerPf,
        BigDecimal esiEmployee,
        BigDecimal esiWages,
        BigDecimal employerEsi,
        BigDecimal edli,
        BigDecimal tds,
        BigDecimal professionalTax,
        BigDecimal otherDeductions,
        BigDecimal totalDeductions,
        BigDecimal net,
        BigDecimal gratuityProvision,
        BigDecimal statutoryBonus,
        String ruleVersion) {
}
