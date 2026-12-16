package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only display summary of one expense claim for the approvals inbox.
 * Foundation contract so approvals never imports the expenses module; the
 * adapter is expenses-owned. Tenant-scoped, soft-deleted rows ignored.
 */
public interface ExpenseApprovalSummaryPort {

    record ExpenseApprovalSummary(
            String employeeName,
            String title,
            String category,
            String amount,
            String expenseDate) {
    }

    Optional<ExpenseApprovalSummary> summarize(String tenantId, String claimId);
}
