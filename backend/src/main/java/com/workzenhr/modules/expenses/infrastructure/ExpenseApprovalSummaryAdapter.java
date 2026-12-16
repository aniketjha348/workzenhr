package com.workzenhr.modules.expenses.infrastructure;

import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.ExpenseApprovalSummaryPort;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Expenses-owned adapter for {@link ExpenseApprovalSummaryPort}: turns one
 * claim into the inbox line ("Asha Rao · Airport taxi", "Travel · 4500.00 ·
 * 2026-12-20"). Missing employee rows degrade to the employee id so an inbox
 * row is never lost.
 */
@Component
public class ExpenseApprovalSummaryAdapter implements ExpenseApprovalSummaryPort {

    private final ExpenseClaimRepository expenseClaimRepository;
    private final EmployeeDirectoryPort employeeDirectory;

    public ExpenseApprovalSummaryAdapter(ExpenseClaimRepository expenseClaimRepository,
                                         EmployeeDirectoryPort employeeDirectory) {
        this.expenseClaimRepository = expenseClaimRepository;
        this.employeeDirectory = employeeDirectory;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ExpenseApprovalSummary> summarize(String tenantId, String claimId) {
        if (tenantId == null || claimId == null) {
            return Optional.empty();
        }
        Optional<ExpenseClaim> found =
                expenseClaimRepository.findByIdAndTenantIdAndDeletedAtIsNull(claimId, tenantId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ExpenseClaim claim = found.get();

        String employeeName = claim.getEmployeeId();
        if (employeeDirectory != null && claim.getEmployeeId() != null) {
            Map<String, EmployeeDirectoryPort.EmployeeSummary> byId =
                    employeeDirectory.summariesById(tenantId, List.of(claim.getEmployeeId()));
            EmployeeDirectoryPort.EmployeeSummary summary =
                    byId == null ? null : byId.get(claim.getEmployeeId());
            if (summary != null && summary.displayName() != null && !summary.displayName().isBlank()) {
                employeeName = summary.displayName();
            }
        }

        BigDecimal amount = claim.getAmount();
        return Optional.of(new ExpenseApprovalSummary(
                employeeName,
                claim.getTitle(),
                claim.getCategory(),
                amount == null ? null : amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                claim.getExpenseDate()));
    }
}
