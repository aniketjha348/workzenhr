package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Audit finding (loan authorization): a self-service caller (a non-null
 * {@code callerEmployeeId}) may only file or cancel loans for their own
 * employee profile. The privilege decision lives in the controller; this
 * test proves the service's half of the contract — including that a forged
 * employee id is refused with 403 <em>and</em> never persisted.
 */
class LoanOwnershipTest {

    private static final String TENANT = "tenant-a";
    private static final String VICTIM = "emp-victim";
    private static final String SELF = "emp-self";

    private final EmployeeLoanRepository loanRepository = mock(EmployeeLoanRepository.class);
    private final LoanInstallmentRepository installmentRepository = mock(LoanInstallmentRepository.class);
    private final LoanServiceImpl service = new LoanServiceImpl(loanRepository, installmentRepository);

    private static LoanCreateRequest requestFor(String employeeId) {
        return new LoanCreateRequest(employeeId, "LOAN", new BigDecimal("50000"), BigDecimal.ZERO,
                10, null, LocalDate.of(2026, 1, 1), "personal");
    }

    @Test
    void selfServiceCallerCannotFileForAnotherEmployee() {
        assertThatThrownBy(() -> service.createEmployeeLoan(TENANT, "self@acme.test", SELF,
                requestFor(VICTIM)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.status()).isEqualTo(403);
                    assertThat(be.errorCode()).isEqualTo(ErrorCodes.FORBIDDEN);
                });
        verify(loanRepository, never()).save(any());
    }

    @Test
    void selfServiceCallerFilesForThemselvesEvenWhenBodyOmitsEmployee() {
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeLoanResponse created = service.createEmployeeLoan(TENANT, "self@acme.test", SELF,
                requestFor(null));

        assertThat(created.employeeId()).isEqualTo(SELF);
    }

    @Test
    void privilegedCallerMayFileForAnotherEmployee() {
        when(loanRepository.save(any(EmployeeLoan.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeLoanResponse created = service.createEmployeeLoan(TENANT, "hr@acme.test", null,
                requestFor(VICTIM));

        assertThat(created.employeeId()).isEqualTo(VICTIM);
    }

    @Test
    void selfServiceCallerCannotCancelAnotherEmployeesLoan() {
        EmployeeLoan loan = new EmployeeLoan();
        loan.setId("loan-1");
        loan.setTenantId(TENANT);
        loan.setEmployeeId(VICTIM);
        loan.setStatus("PENDING");
        when(loanRepository.findByTenantIdAndId(TENANT, "loan-1")).thenReturn(Optional.of(loan));

        assertThatThrownBy(() -> service.cancelEmployeeLoan(TENANT, "self@acme.test", SELF, "loan-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).status()).isEqualTo(403));

        assertThat(loan.getStatus()).isEqualTo("PENDING");
        verify(loanRepository, never()).save(any());
    }
}
