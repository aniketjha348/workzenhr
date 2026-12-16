package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Arrears breakup of one payslip (Wave F5): every arrears line folded into
 * the payslip's payout run for the payslip's employee, ordered by past
 * period (component rows first, the {@code __STATUTORY__} row last within
 * each period). {@code hasArrears} is exactly "lines is non-empty"; a
 * payslip with no arrears returns an empty list, never null.
 */
public record PayslipArrearsResponse(String payslipId, String payrollRunId, String employeeId, boolean hasArrears, List<PayslipArrearsLineResponse> lines) {
}
