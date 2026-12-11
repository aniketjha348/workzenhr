package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.domain.LoanInstallment;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Task 9 (audit-fix): approve empty-schedule guard and settle installment retirement. */
class LoanServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String LOAN_ID = "loan-1";

    private final EmployeeLoanRepository loanRepository = mock(EmployeeLoanRepository.class);
    private final LoanInstallmentRepository installmentRepository = mock(LoanInstallmentRepository.class);
    private final LoanServiceImpl service = new LoanServiceImpl(loanRepository, installmentRepository);

    private static EmployeeLoan loan(String status, String principal, String rate, String emi,
                                     int tenure, String outstanding) {
        EmployeeLoan loan = new EmployeeLoan();
        loan.setId(LOAN_ID);
        loan.setTenantId(TENANT);
        loan.setEmployeeId("emp-1");
        loan.setStatus(status);
        loan.setPrincipal(new BigDecimal(principal));
        loan.setInterestRate(rate == null ? null : new BigDecimal(rate));
        loan.setEmiAmount(emi == null ? null : new BigDecimal(emi));
        loan.setTenureMonths(tenure);
        loan.setStartDate(LocalDate.of(2026, 4, 1));
        loan.setOutstandingPrincipal(new BigDecimal(outstanding));
        return loan;
    }

    private static LoanInstallment installment(int month, int year, String principalPortion,
                                               String interestPortion, String status) {
        LoanInstallment installment = new LoanInstallment();
        installment.setId("inst-" + year + "-" + month + "-" + status);
        installment.setTenantId(TENANT);
        installment.setLoanId(LOAN_ID);
        installment.setPeriodMonth(month);
        installment.setPeriodYear(year);
        installment.setPrincipalPortion(new BigDecimal(principalPortion));
        installment.setInterestPortion(new BigDecimal(interestPortion));
        installment.setAmount(new BigDecimal(principalPortion).add(new BigDecimal(interestPortion)));
        installment.setStatus(status);
        return installment;
    }

    @Test
    void approveRejectsEmptyScheduleAndPersistsNothing() {
        // EMI 100 <= first month's interest on 100000 @ 24% (2000): LoanCalculator yields no rows.
        EmployeeLoan loan = loan("PENDING", "100000", "24", "100", 12, "100000");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(loan));

        assertThatThrownBy(() -> service.approveEmployeeLoan(TENANT, "hr@acme.test", LOAN_ID))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("schedule");
                });

        verify(installmentRepository, never()).save(any(LoanInstallment.class));
        assertThat(loan.getStatus()).isEqualTo("PENDING");
        assertThat(loan.getApprovedAt()).isNull();
    }

    @Test
    void approveHappyPathPersistsScheduleSummingToPrincipal() {
        EmployeeLoan loan = loan("PENDING", "120000", "0", "10000", 12, "120000");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(loan));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of());

        EmployeeLoanResponse response = service.approveEmployeeLoan(TENANT, "hr@acme.test", LOAN_ID);

        assertThat(response.status()).isEqualTo("APPROVED");
        ArgumentCaptor<LoanInstallment> captor = ArgumentCaptor.forClass(LoanInstallment.class);
        verify(installmentRepository, times(12)).save(captor.capture());
        BigDecimal principalTotal = captor.getAllValues().stream()
                .map(LoanInstallment::getPrincipalPortion)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(principalTotal).isEqualByComparingTo("120000");
        LoanInstallment first = captor.getAllValues().get(0);
        assertThat(first.getPeriodYear()).isEqualTo(2026);
        assertThat(first.getPeriodMonth()).isEqualTo(4);
        assertThat(first.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void settlePartialRetiresOldestPendingFirstAndReducesNextPrincipal() {
        EmployeeLoan loan = loan("APPROVED", "11000", "12", "1000", 12, "10000");
        LoanInstallment alreadyRecovered = installment(12, 2025, "1000", "100", "RECOVERED");
        LoanInstallment apr = installment(1, 2026, "4000", "400", "PENDING");
        LoanInstallment feb = installment(2, 2026, "4000", "400", "PENDING");
        LoanInstallment mar = installment(3, 2026, "2000", "200", "PENDING");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(loan));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of(alreadyRecovered, apr, feb, mar));

        // 5000 against outstanding 10000: covers apr's 4000 principal in full,
        // then 1000 of feb's principal (amount drops by the same 1000, interest kept).
        service.settleEmployeeLoan(TENANT, "hr@acme.test", LOAN_ID,
                new LoanSettleRequest(new BigDecimal("5000"), "employee repaid directly"));

        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("5000");
        assertThat(loan.getStatus()).isEqualTo("APPROVED");
        verify(installmentRepository).deleteAll(List.of(apr));
        assertThat(feb.getPrincipalPortion()).isEqualByComparingTo("3000");
        assertThat(feb.getAmount()).isEqualByComparingTo("3400");
        assertThat(feb.getInterestPortion()).isEqualByComparingTo("400");
        assertThat(feb.getStatus()).isEqualTo("PENDING");
        // Sum of remaining PENDING principal == outstanding after the settle.
        assertThat(feb.getPrincipalPortion().add(mar.getPrincipalPortion()))
                .isEqualByComparingTo(loan.getOutstandingPrincipal());
        assertThat(mar.getPrincipalPortion()).isEqualByComparingTo("2000");
        assertThat(alreadyRecovered.getStatus()).isEqualTo("RECOVERED");
        ArgumentCaptor<LoanInstallment> captor = ArgumentCaptor.forClass(LoanInstallment.class);
        verify(installmentRepository, times(1)).save(captor.capture());
        assertThat(captor.getValue()).isSameAs(feb);
    }

    @Test
    void settleCoveringOutstandingClosesLoanAndRetiresAllPending() {
        EmployeeLoan loan = loan("APPROVED", "10000", "12", "1000", 12, "10000");
        LoanInstallment apr = installment(1, 2026, "4000", "400", "PENDING");
        LoanInstallment feb = installment(2, 2026, "6000", "600", "PENDING");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(loan));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of(apr, feb));

        service.settleEmployeeLoan(TENANT, "hr@acme.test", LOAN_ID,
                new LoanSettleRequest(new BigDecimal("10000"), "exit settlement"));

        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("0");
        assertThat(loan.getStatus()).isEqualTo("CLOSED");
        assertThat(loan.getClosedAt()).isNotNull();
        verify(installmentRepository).deleteAll(List.of(apr, feb));
        verify(installmentRepository, never()).save(any(LoanInstallment.class));
    }
}
