package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Payslip wire DTO. {@code hasArrears} (Wave BK follow-up) is the batch
 * presence flag: true when persisted arrears lines exist for this payslip's
 * (payout run, employee) pair. It is additive at the end of the record; the
 * legacy-arity constructor below defaults it to {@code false} so pre-existing
 * call sites (e.g. run-detail/export mappings that do not batch-load arrears)
 * keep compiling and serialise the flag as false.
 *
 * <p>Task 13 (audit §7b H1): identity/period enrichment appended at the end —
 * {@code employeeName/employeeCode} (batch profile lookup; name falls back to
 * the employee id in the mapper) and {@code periodMonth/periodYear/runStatus}
 * (batch run lookup). The pre-enrichment arities above delegate nulls.
 * {@code paymentHoldReason} (issue #106) is the last field: why a payment is
 * deliberately held, null unless {@code paymentStatus} is HELD.
 */
public record PayslipResponse(String id, String payrollRunId, String employeeId, Integer workingDays, BigDecimal paidDays, BigDecimal lopDays, BigDecimal basic, BigDecimal hra, BigDecimal allowances, BigDecimal variablePay, BigDecimal gross, BigDecimal pfEmployee, BigDecimal pfWages, BigDecimal epsWages, BigDecimal employerPf, BigDecimal esiEmployee, BigDecimal esiWages, BigDecimal employerEsi, BigDecimal edli, BigDecimal tds, BigDecimal professionalTax, BigDecimal lwf, BigDecimal lwfEmployer, BigDecimal otherDeductions, BigDecimal totalDeductions, BigDecimal net, BigDecimal gratuityProvision, BigDecimal statutoryBonus, Integer ruleVersion, String paymentStatus, LocalDate paymentDate, String paymentReference, String paymentFailureReason, String templateId, String calculationSnapshot, boolean hasArrears, String employeeName, String employeeCode, Integer periodMonth, Integer periodYear, String runStatus, String paymentHoldReason) {

    /** Compat constructor (badge arity, Task 13): enrichment fields default to null. */
    public PayslipResponse(String id, String payrollRunId, String employeeId, Integer workingDays, BigDecimal paidDays, BigDecimal lopDays, BigDecimal basic, BigDecimal hra, BigDecimal allowances, BigDecimal variablePay, BigDecimal gross, BigDecimal pfEmployee, BigDecimal pfWages, BigDecimal epsWages, BigDecimal employerPf, BigDecimal esiEmployee, BigDecimal esiWages, BigDecimal employerEsi, BigDecimal edli, BigDecimal tds, BigDecimal professionalTax, BigDecimal lwf, BigDecimal lwfEmployer, BigDecimal otherDeductions, BigDecimal totalDeductions, BigDecimal net, BigDecimal gratuityProvision, BigDecimal statutoryBonus, Integer ruleVersion, String paymentStatus, LocalDate paymentDate, String paymentReference, String paymentFailureReason, String templateId, String calculationSnapshot, boolean hasArrears) {
        this(id, payrollRunId, employeeId, workingDays, paidDays, lopDays, basic, hra, allowances, variablePay, gross, pfEmployee, pfWages, epsWages, employerPf, esiEmployee, esiWages, employerEsi, edli, tds, professionalTax, lwf, lwfEmployer, otherDeductions, totalDeductions, net, gratuityProvision, statutoryBonus, ruleVersion, paymentStatus, paymentDate, paymentReference, paymentFailureReason, templateId, calculationSnapshot, hasArrears, null, null, null, null, null, null);
    }

    /** Compat constructor (pre-badge arity): {@code hasArrears} defaults to false. */
    public PayslipResponse(String id, String payrollRunId, String employeeId, Integer workingDays, BigDecimal paidDays, BigDecimal lopDays, BigDecimal basic, BigDecimal hra, BigDecimal allowances, BigDecimal variablePay, BigDecimal gross, BigDecimal pfEmployee, BigDecimal pfWages, BigDecimal epsWages, BigDecimal employerPf, BigDecimal esiEmployee, BigDecimal esiWages, BigDecimal employerEsi, BigDecimal edli, BigDecimal tds, BigDecimal professionalTax, BigDecimal lwf, BigDecimal lwfEmployer, BigDecimal otherDeductions, BigDecimal totalDeductions, BigDecimal net, BigDecimal gratuityProvision, BigDecimal statutoryBonus, Integer ruleVersion, String paymentStatus, LocalDate paymentDate, String paymentReference, String paymentFailureReason, String templateId, String calculationSnapshot) {
        this(id, payrollRunId, employeeId, workingDays, paidDays, lopDays, basic, hra, allowances, variablePay, gross, pfEmployee, pfWages, epsWages, employerPf, esiEmployee, esiWages, employerEsi, edli, tds, professionalTax, lwf, lwfEmployer, otherDeductions, totalDeductions, net, gratuityProvision, statutoryBonus, ruleVersion, paymentStatus, paymentDate, paymentReference, paymentFailureReason, templateId, calculationSnapshot, false, null, null, null, null, null, null);
    }
}
