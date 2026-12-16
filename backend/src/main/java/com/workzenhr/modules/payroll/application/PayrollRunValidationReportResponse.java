package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Read-only validation report for one run (Wave R1). Severity contract
 * (deliberately simple for this slice): every per-employee issue is an
 * ERROR and lands in {@code errors}; {@code warnings} is the reserved
 * grouping and is currently always empty. The counters/lists
 * ({@code unpaidPayslipCount}, {@code negativeNetEmployeeIds},
 * {@code zeroGrossEmployeeIds}) are informational summaries of the same
 * payslips, not a second severity tier. The report never blocks or
 * mutates the run -- it is the pre-approval checklist.
 *
 * <p>Checks (from payslip + payroll-profile facts available without any
 * new port): NEGATIVE_NET, ZERO_GROSS, MISSING_EMPLOYEE_PROFILE,
 * MISSING_UAN. Missing bank-account/IFSC/PAN checks are a documented
 * follow-up: {@code EmployeePayrollProfilePort} carries no bank/PAN
 * fields and that port (read-only this slice) must first expose presence
 * facts -- see {@code PayrollRunValidationReportAssembler}.
 */
public record PayrollRunValidationReportResponse(
        String runId, Integer periodMonth, Integer periodYear, String runType, String payGroupId,
        String status, int totalPayslips, int errorCount, int warningCount,
        List<ValidationIssue> errors, List<ValidationIssue> warnings,
        int unpaidPayslipCount, List<String> negativeNetEmployeeIds, List<String> zeroGrossEmployeeIds) {

    /** One per-employee finding; severity is ERROR for every check today. */
    public record ValidationIssue(String employeeId, String payslipId, String code,
                                  String severity, String message) {
    }
}
