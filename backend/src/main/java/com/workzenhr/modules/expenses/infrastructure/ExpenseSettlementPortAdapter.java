package com.workzenhr.modules.expenses.infrastructure;

import com.workzenhr.platform.tenant.ExpenseSettlementPort;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Expenses-module implementation of the lifecycle-owned F&amp;F port.
 * Sums approved (not yet reimbursed) expense claims for one tenant-scoped
 * employee. Claim status {@code APPROVED} means the company owes the money;
 * once paid the claim moves to {@code REIMBURSED} and drops out of the sum.
 */
@Component
@Transactional(readOnly = true)
public class ExpenseSettlementPortAdapter implements ExpenseSettlementPort {

    private final ExpenseClaimRepository expenseClaimRepository;

    public ExpenseSettlementPortAdapter(ExpenseClaimRepository expenseClaimRepository) {
        this.expenseClaimRepository = expenseClaimRepository;
    }

    @Override
    public BigDecimal outstandingReimbursement(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = expenseClaimRepository
                .sumAmountByTenantIdAndEmployeeIdAndStatus(tenantId, employeeId, "APPROVED");
        return total == null ? BigDecimal.ZERO : total;
    }
}
