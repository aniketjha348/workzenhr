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
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/** Task 9 (audit-fix): approve empty-schedule guard and settle installment retirement. */
class LoanServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String LOAN_ID = "loan-1";

    private final EmployeeLoanRepository loanRepository = mock(EmployeeLoanRepository.class);
    private final LoanInstallmentRepository installmentRepository = mock(LoanInstallmentRepository.class);
    private final LoanServiceImpl service = new LoanServiceImpl(loanRepository, installmentRepository);
    private final EmployeePayrollProfilePort profilePort = mock(EmployeePayrollProfilePort.class);
    private final LoanServiceImpl enrichingService =
            new LoanServiceImpl(loanRepository, installmentRepository, profilePort);

    private static EmployeePayrollProfilePort.EmployeePayrollProfile profile(
            String employeeId, String code, String name) {
        return new EmployeePayrollProfilePort.EmployeePayrollProfile(
                employeeId, false, true, null, null, null, code, name, null, null);
    }

    private void stubSingleProfile() {
        when(profilePort.profilesById(org.mockito.ArgumentMatchers.eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", profile("emp-1", "E001", "Asha Rao")));
    }

    private static List<String> idsOf(Iterable<String> ids) {
        List<String> out = new ArrayList<>();
        ids.forEach(out::add);
        return out;
    }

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

    // --- Task 13 (§7b H3): employeeName/employeeCode enrichment, one batch ---

    @Test
    void listEnrichesNameAndCodeFromOneBatchProfilesCall() {
        EmployeeLoan first = loan("PENDING", "10000", "12", "1000", 12, "10000");
        first.setId("loan-1");
        first.setEmployeeId("emp-1");
        EmployeeLoan second = loan("PENDING", "20000", "12", "2000", 12, "20000");
        second.setId("loan-2");
        second.setEmployeeId("emp-2");
        when(loanRepository.findByTenantIdOrderByCreatedAtDesc(
                org.mockito.ArgumentMatchers.eq(TENANT), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 20), 2));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(
                org.mockito.ArgumentMatchers.eq(TENANT),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of());
        when(profilePort.profilesById(org.mockito.ArgumentMatchers.eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", profile("emp-1", "E001", "Asha Rao")));

        PageResponse<EmployeeLoanResponse> page =
                enrichingService.listEmployeeLoans(TENANT, null, null, 1, 20);

        assertThat(page.items()).hasSize(2);
        assertThat(page.items().get(0).employeeName()).isEqualTo("Asha Rao");
        assertThat(page.items().get(0).employeeCode()).isEqualTo("E001");
        // No profile row for emp-2: name/code stay null (FE types are nullable).
        assertThat(page.items().get(1).employeeName()).isNull();
        assertThat(page.items().get(1).employeeCode()).isNull();
        ArgumentCaptor<Iterable<String>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(profilePort, times(1)).profilesById(org.mockito.ArgumentMatchers.eq(TENANT), captor.capture());
        assertThat(idsOf(captor.getValue())).containsExactlyInAnyOrder("emp-1", "emp-2");
    }

    @Test
    void detailEnrichesSingleEmployeeAndWrapperShapeUnchanged() {
        EmployeeLoan loan = loan("APPROVED", "11000", "12", "1000", 12, "10000");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(loan));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of(installment(4, 2026, "4000", "400", "PENDING")));
        stubSingleProfile();

        EmployeeLoanDetailResponse detail = enrichingService.getEmployeeLoan(TENANT, LOAN_ID);

        // BE wrapper stays {loan, installments} — the FE unwraps at its fetch boundary.
        assertThat(detail.loan().employeeName()).isEqualTo("Asha Rao");
        assertThat(detail.loan().employeeCode()).isEqualTo("E001");
        assertThat(detail.installments()).hasSize(1);
        ArgumentCaptor<Iterable<String>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(profilePort, times(1)).profilesById(org.mockito.ArgumentMatchers.eq(TENANT), captor.capture());
        assertThat(idsOf(captor.getValue())).containsExactly("emp-1");
    }

    @Test
    void createEnrichesSingleEmployee() {
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));
        stubSingleProfile();

        EmployeeLoanResponse response = enrichingService.createEmployeeLoan(TENANT, "hr@acme.test", null,
                new LoanCreateRequest("emp-1", "LOAN", new BigDecimal("120000"),
                        new BigDecimal("0"), 12, new BigDecimal("10000"),
                        LocalDate.of(2026, 4, 1), "medical"));

        assertThat(response.employeeName()).isEqualTo("Asha Rao");
        assertThat(response.employeeCode()).isEqualTo("E001");
        verify(profilePort, times(1)).profilesById(org.mockito.ArgumentMatchers.eq(TENANT), any());
    }

    @Test
    void approveCancelAndSettleEnrichSingleEmployee() {
        // approve
        EmployeeLoan pending = loan("PENDING", "120000", "0", "10000", 12, "120000");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(pending));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of());
        stubSingleProfile();
        EmployeeLoanResponse approved = enrichingService.approveEmployeeLoan(TENANT, "hr@acme.test", LOAN_ID);
        assertThat(approved.employeeName()).isEqualTo("Asha Rao");
        assertThat(approved.employeeCode()).isEqualTo("E001");

        // cancel
        EmployeeLoan cancellable = loan("APPROVED", "11000", "12", "1000", 12, "10000");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(cancellable));
        EmployeeLoanResponse cancelled = enrichingService.cancelEmployeeLoan(TENANT, "hr@acme.test", null, LOAN_ID);
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(cancelled.employeeName()).isEqualTo("Asha Rao");

        // settle
        EmployeeLoan settleable = loan("APPROVED", "11000", "12", "1000", 12, "10000");
        LoanInstallment apr = installment(4, 2026, "4000", "400", "PENDING");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(settleable));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of(apr));
        EmployeeLoanResponse settled = enrichingService.settleEmployeeLoan(TENANT, "hr@acme.test", LOAN_ID,
                new LoanSettleRequest(new BigDecimal("1000"), "employee repaid directly"));
        assertThat(settled.employeeName()).isEqualTo("Asha Rao");
        assertThat(settled.employeeCode()).isEqualTo("E001");

        // One single-id profilesById per enriching call (approve + cancel + settle).
        verify(profilePort, times(3)).profilesById(org.mockito.ArgumentMatchers.eq(TENANT), any());
    }

    @Test
    void legacyServiceWithoutProfilePortLeavesNameAndCodeNull() {
        EmployeeLoan loan = loan("APPROVED", "11000", "12", "1000", 12, "10000");
        when(loanRepository.findByTenantIdAndId(TENANT, LOAN_ID)).thenReturn(Optional.of(loan));
        when(installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(TENANT, LOAN_ID))
                .thenReturn(List.of());

        EmployeeLoanResponse response = service.cancelEmployeeLoan(TENANT, "hr@acme.test", null, LOAN_ID);

        assertThat(response.employeeName()).isNull();
        assertThat(response.employeeCode()).isNull();
    }
}
