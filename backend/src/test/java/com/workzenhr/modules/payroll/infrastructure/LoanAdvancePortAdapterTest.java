package com.workzenhr.modules.payroll.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** F&F loan/advance source: outstanding principal on approved loans, tenant+employee scoped. */
class LoanAdvancePortAdapterTest {

    private final EmployeeLoanRepository repository = mock(EmployeeLoanRepository.class);
    private final LoanAdvancePortAdapter adapter = new LoanAdvancePortAdapter(repository);

    @Test
    void sumsOutstandingPrincipalOnActiveLoans() {
        when(repository.sumOutstandingApprovedByEmployee("tenant-1", "emp-1"))
                .thenReturn(new BigDecimal("12000.00"));

        assertThat(adapter.outstandingAdvances("tenant-1", "emp-1"))
                .isEqualByComparingTo("12000.00");
    }

    @Test
    void nullSumBecomesZero() {
        when(repository.sumOutstandingApprovedByEmployee("tenant-1", "emp-1")).thenReturn(null);

        assertThat(adapter.outstandingAdvances("tenant-1", "emp-1")).isEqualByComparingTo("0");
    }

    @Test
    void blankScopeReturnsZeroWithoutTouchingTheDatabase() {
        assertThat(adapter.outstandingAdvances(null, "emp-1")).isEqualByComparingTo("0");
        assertThat(adapter.outstandingAdvances("  ", "emp-1")).isEqualByComparingTo("0");
        assertThat(adapter.outstandingAdvances("tenant-1", null)).isEqualByComparingTo("0");
        assertThat(adapter.outstandingAdvances("tenant-1", " ")).isEqualByComparingTo("0");
        verifyNoInteractions(repository);
    }
}
