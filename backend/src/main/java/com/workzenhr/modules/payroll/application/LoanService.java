package com.workzenhr.modules.payroll.application;

public interface LoanService {

    PageResponse<EmployeeLoanResponse> listEmployeeLoans(String tenantId, String status, String employeeId, Integer page, Integer pageSize);

    EmployeeLoanDetailResponse getEmployeeLoan(String tenantId, String loanId);

    /**
     * Requests a loan.
     *
     * @param callerEmployeeId the acting employee from the session, or
     *     {@code null} when the caller holds the privileged
     *     {@code payroll:approve} capability and may file a request on any
     *     employee's behalf. A non-null value binds the loan to that employee
     *     regardless of the {@code employeeId} in the request body — the
     *     caller decides the value, the service never re-derives it.
     * @throws com.workzenhr.common.BusinessException 403 when a non-null
     *     {@code callerEmployeeId} is asked to file for a different employee
     */
    EmployeeLoanResponse createEmployeeLoan(String tenantId, String actorEmail,
                                            String callerEmployeeId, LoanCreateRequest request);

    EmployeeLoanResponse approveEmployeeLoan(String tenantId, String actorEmail, String loanId);

    /**
     * Cancels a pending or approved loan.
     *
     * @param callerEmployeeId same contract as {@link #createEmployeeLoan}:
     *     {@code null} means the privileged caller, non-null means the loan
     *     must belong to that employee (403 otherwise).
     */
    EmployeeLoanResponse cancelEmployeeLoan(String tenantId, String actorEmail,
                                            String callerEmployeeId, String loanId);

    EmployeeLoanResponse settleEmployeeLoan(String tenantId, String actorEmail, String loanId, LoanSettleRequest request);

}
