package com.workzenhr.modules.payroll.application;

/**
 * On every method the {@code employeeId} parameter is the
 * controller-authorized effective scope (audit H-3): non-null restricts
 * reads to that employee; {@code null} is the authorized workspace scope
 * for {@code payroll:read_all} holders, computed by the controller from
 * permissions — this service never widens scope from a blank employee id
 * of its own accord beyond the param-only semantics below.
 */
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
