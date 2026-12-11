package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;
import com.workzenhr.modules.payroll.domain.InvestmentProof;
import com.workzenhr.modules.payroll.domain.LoanInstallment;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.domain.TemplateComponent;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** Lifecycle tests split from PayrollRunServiceImplTest (mechanical file-size refactor; every test preserved verbatim). Shared fixtures live in PayrollRunServiceImplTestBase. */
class PayrollRunServiceImplLifecycleTest extends PayrollRunServiceImplTestBase {

    @Test
    void recalculateRefusesPaidRun() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("PAID")));

        assertThatThrownBy(() -> service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("Only a draft or submitted run can be recalculated");
                });
        verify(payslipRepository, never()).save(any());
    }

    @Test
    void lockFromPaidAndReverseFromPaidLifecycle() {
        PayrollRun paid = run("PAID");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(paid));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(installmentRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID)).thenReturn(List.of());

        PayrollRunResponse locked = service.lockPayrollRun(TENANT, "cfo@acme.test", RUN_ID);
        assertThat(locked.status()).isEqualTo("LOCKED");
        assertThat(paid.getLockedBy()).isEqualTo("cfo@acme.test");
        assertThat(paid.getLockedAt()).isNotNull();

        assertThatThrownBy(() -> service.reversePayrollRun(TENANT, "cfo@acme.test", RUN_ID,
                new ReversePayrollRunRequest("oops")))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("locked run cannot be reversed");
                });

        PayrollRun paidAgain = run("PAID");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(paidAgain));
        PayrollRunResponse reversed = service.reversePayrollRun(TENANT, "cfo@acme.test", RUN_ID,
                new ReversePayrollRunRequest("duplicate payment"));
        assertThat(reversed.status()).isEqualTo("REVERSED");
        assertThat(reversed.reversalReason()).isEqualTo("duplicate payment");
        assertThat(reversed.reversedAt()).isNotNull();

        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run("DRAFT")));
        assertThatThrownBy(() -> service.lockPayrollRun(TENANT, "cfo@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    @Test
    void submitMovesDraftToPendingApprovalAndStampsActor() {
        PayrollRun run = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));

        PayrollRunResponse response = service.submitPayrollRun(TENANT, "  hr@acme.test ", RUN_ID);

        assertThat(response.status()).isEqualTo("PENDING_APPROVAL");
        assertThat(run.getProcessedBy()).isEqualTo("hr@acme.test");
        assertThat(run.getProcessedAt()).isNotNull();
    }

    @Test
    void submitRejectsARunThatIsNotDraft() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));

        assertThatThrownBy(() -> service.submitPayrollRun(TENANT, "hr@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(runRepository, never()).save(any());
    }

    @Test
    void approveRequiresPendingApproval() {
        PayrollRun run = run("PENDING_APPROVAL");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID).status())
                .isEqualTo("APPROVED");
        assertThat(run.getApprovedBy()).isEqualTo("cfo@acme.test");

        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(run("DRAFT")));
        assertThatThrownBy(() -> service.approvePayrollRun(TENANT, "cfo@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    @Test
    void cancelIsBlockedOncePaidButAllowedAfterApproval() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("PAID")));
        assertThatThrownBy(() -> service.cancelPayrollRun(TENANT, "hr@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("cannot be cancelled");
                });

        PayrollRun approved = run("APPROVED");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(approved));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.cancelPayrollRun(TENANT, "hr@acme.test", RUN_ID).status())
                .isEqualTo("CANCELLED");
    }

    @Test
    void cancelRevertsRecoveredLoanInstallmentAndReopensClosedLoan() {
        PayrollRun draft = run("DRAFT");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(draft));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));

        // Final installment recovered at compute time: principal deducted, loan CLOSED.
        LoanInstallment installment = recoveredInstallment();
        installment.setRecoveredAt(LocalDateTime.now());
        when(installmentRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(installment));
        when(installmentRepository.save(any(LoanInstallment.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeLoan loan = new EmployeeLoan();
        loan.setId("loan-1");
        loan.setTenantId(TENANT);
        loan.setEmployeeId("emp-1");
        loan.setStatus("CLOSED");
        loan.setOutstandingPrincipal(BigDecimal.ZERO);
        loan.setClosedAt(LocalDateTime.now());
        when(loanRepository.findByTenantIdAndId(TENANT, "loan-1")).thenReturn(Optional.of(loan));
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));

        PayrollRunResponse response = service.cancelPayrollRun(TENANT, "hr@acme.test", RUN_ID);

        assertThat(response.status()).isEqualTo("CANCELLED");
        assertThat(installment.getStatus()).isEqualTo("PENDING");
        assertThat(installment.getPayrollRunId()).isNull();
        assertThat(installment.getRecoveredAt()).isNull();
        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("4500");
        assertThat(loan.getStatus()).isEqualTo("APPROVED");
        assertThat(loan.getClosedAt()).isNull();
    }

    @Test
    void markPaidOnlyWorksFromApproved() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("PENDING_APPROVAL")));
        assertThatThrownBy(() -> service.markPayrollRunPaid(TENANT, "hr@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));

        PayrollRun approved = run("APPROVED");
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID)).thenReturn(Optional.of(approved));
        when(runRepository.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));

        service.markPayrollRunPaid(TENANT, "hr@acme.test", RUN_ID);
        assertThat(approved.getStatus()).isEqualTo("PAID");
        assertThat(approved.getPaidAt()).isNotNull();
    }

    @Test
    void unknownRunIsNotFoundRatherThanSilentlyCreated() {
        when(runRepository.findByTenantIdAndId(anyString(), anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submitPayrollRun(TENANT, "hr@acme.test", "missing"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(404);
                    assertThat(error.errorCode()).isEqualTo("NOT_FOUND");
                });
    }

    @Test
    void markPaidRefusesWhileAPayablePayslipIsStillUnpaid() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));
        when(payslipRepository.findByTenantIdAndPayrollRunId(TENANT, RUN_ID))
                .thenReturn(List.of(payslip("emp-1", "500.00")));

        assertThatThrownBy(() -> service.markPayrollRunPaid(TENANT, "hr@acme.test", RUN_ID))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("emp-1");
                });
        verify(runRepository, never()).save(any());
    }

    @Test
    void recalculateRefusesAnApprovedRun() {
        when(runRepository.findByTenantIdAndId(TENANT, RUN_ID))
                .thenReturn(Optional.of(run("APPROVED")));

        assertThatThrownBy(() -> service.recalculatePayrollRun(TENANT, "hr@acme.test", RUN_ID,
                new PayrollRunRecalculateRequest(false)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(payslipRepository, never()).save(any());
    }
}
