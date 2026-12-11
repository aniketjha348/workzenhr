package com.workzenhr.modules.payroll.application;

public interface LoanService {

    PageResponse<EmployeeLoanResponse> listEmployeeLoans(String tenantId, String status, String employeeId, Integer page, Integer pageSize);

    EmployeeLoanDetailResponse getEmployeeLoan(String tenantId, String loanId);

    EmployeeLoanResponse createEmployeeLoan(String tenantId, String actorEmail, LoanCreateRequest request);

    EmployeeLoanResponse approveEmployeeLoan(String tenantId, String actorEmail, String loanId);

    EmployeeLoanResponse cancelEmployeeLoan(String tenantId, String actorEmail, String loanId);

    EmployeeLoanResponse settleEmployeeLoan(String tenantId, String actorEmail, String loanId, LoanSettleRequest request);

}
