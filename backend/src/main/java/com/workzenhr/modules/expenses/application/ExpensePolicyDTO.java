package com.workzenhr.modules.expenses.application;

import java.math.BigDecimal;

/**
 * One expense category's reimbursement policy (issue #115).
 *
 * <p>{@code configured=false} marks a category with no stored row: limits are
 * null and receipts are optional, exactly how the service treats a missing
 * row. The UI shows such rows as "No limit set".
 */
public record ExpensePolicyDTO(
        String category,
        BigDecimal monthlyLimit,
        BigDecimal annualLimit,
        boolean receiptRequired,
        boolean configured) {
}
