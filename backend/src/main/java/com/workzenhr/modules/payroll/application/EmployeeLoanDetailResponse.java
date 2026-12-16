package com.workzenhr.modules.payroll.application;

import java.util.List;

public record EmployeeLoanDetailResponse(EmployeeLoanResponse loan, List<LoanInstallmentResponse> installments) {
}
