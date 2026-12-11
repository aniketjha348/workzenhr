package com.workzenhr.modules.payroll.application;

public interface PayslipService {

    PageResponse<PayslipResponse> listPayslipsForActor(String tenantId, String employeeId, String runId, String scope, Integer page, Integer pageSize);

    PayslipResponse getPayslipForActor(String tenantId, String employeeId, String payslipId);

    /**
     * Wave F5: the arrears breakup folded into this payslip (same tenant +
     * self-scope rules as {@link #getPayslipForActor}). Empty when the
     * payslip's run/employee has no persisted arrears lines.
     */
    PayslipArrearsResponse getPayslipArrearsForActor(String tenantId, String employeeId, String payslipId);

}
