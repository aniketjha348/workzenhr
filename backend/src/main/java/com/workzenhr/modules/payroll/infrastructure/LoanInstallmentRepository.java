package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.LoanInstallment;

public interface LoanInstallmentRepository extends JpaRepository<LoanInstallment, String> {

    List<LoanInstallment> findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(String tenantId, String loanId);
    List<LoanInstallment> findByTenantIdAndStatusAndPeriodYearAndPeriodMonth(String tenantId, String status, Integer periodYear, Integer periodMonth);
    long countByTenantIdAndLoanIdAndStatus(String tenantId, String loanId, String status);
    List<LoanInstallment> findByTenantIdAndPayrollRunId(String tenantId, String payrollRunId);
}
