package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.workzenhr.modules.payroll.domain.LoanInstallment;

public interface LoanInstallmentRepository extends JpaRepository<LoanInstallment, String> {

    List<LoanInstallment> findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(String tenantId, String loanId);

    /**
     * Task 9 (C3): every PENDING installment due on or before the given period
     * ({@code (periodYear, periodMonth) <= (year, month)}), oldest period first
     * (then earliest created). An installment a prior period's budget could not
     * cover stays PENDING; the old exact-period finder never re-fetched it, so
     * later runs leapfrogged it and the loan could never close cleanly.
     */
    @Query("select i from LoanInstallment i where i.tenantId = :tenantId and i.status = :status "
            + "and (i.periodYear < :periodYear "
            + "or (i.periodYear = :periodYear and i.periodMonth <= :periodMonth)) "
            + "order by i.periodYear asc, i.periodMonth asc, i.createdAt asc")
    List<LoanInstallment> findPendingDueOnOrBeforePeriod(@Param("tenantId") String tenantId,
                                                         @Param("status") String status,
                                                         @Param("periodYear") Integer periodYear,
                                                         @Param("periodMonth") Integer periodMonth);

    long countByTenantIdAndLoanIdAndStatus(String tenantId, String loanId, String status);
    List<LoanInstallment> findByTenantIdAndPayrollRunId(String tenantId, String payrollRunId);
}
