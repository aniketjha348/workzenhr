package com.workzenhr.modules.expenses.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** F&F reimbursement source: approved-but-unpaid claims, tenant+employee scoped. */
class ExpenseSettlementPortAdapterTest {

    private final ExpenseClaimRepository repository = mock(ExpenseClaimRepository.class);
    private final ExpenseSettlementPortAdapter adapter = new ExpenseSettlementPortAdapter(repository);

    @Test
    void sumsApprovedClaimsForEmployee() {
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus("tenant-1", "emp-1", "APPROVED"))
                .thenReturn(new BigDecimal("2450.50"));

        assertThat(adapter.outstandingReimbursement("tenant-1", "emp-1"))
                .isEqualByComparingTo("2450.50");
    }

    @Test
    void nullSumBecomesZero() {
        when(repository.sumAmountByTenantIdAndEmployeeIdAndStatus("tenant-1", "emp-1", "APPROVED"))
                .thenReturn(null);

        assertThat(adapter.outstandingReimbursement("tenant-1", "emp-1")).isEqualByComparingTo("0");
    }

    @Test
    void blankScopeReturnsZeroWithoutTouchingTheDatabase() {
        assertThat(adapter.outstandingReimbursement(null, "emp-1")).isEqualByComparingTo("0");
        assertThat(adapter.outstandingReimbursement("  ", "emp-1")).isEqualByComparingTo("0");
        assertThat(adapter.outstandingReimbursement("tenant-1", null)).isEqualByComparingTo("0");
        assertThat(adapter.outstandingReimbursement("tenant-1", "")).isEqualByComparingTo("0");
        verifyNoInteractions(repository);
    }
}
