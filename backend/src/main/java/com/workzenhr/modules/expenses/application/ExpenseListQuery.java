package com.workzenhr.modules.expenses.application;

/**
 * Port of {@code ExpenseListQuerySchema} in
 * {@code validators/expense-claim.schema.ts} ({@code GET /expenses} query).
 *
 * <p>{@code scope} is {@code mine | all} (absent falls back to {@code mine};
 * {@code all} additionally requires {@code expenses:read_all} or
 * {@code expenses:approve} in the service). {@code status} is one of
 * {@code DRAFT | SUBMITTED | APPROVED | REJECTED | REIMBURSED}.
 * {@code employeeId} narrows the workspace ({@code all}) list to one employee
 * (issue #115 filter chip; ignored for {@code mine}, which is always the
 * caller). {@code page} defaults to 1 and {@code pageSize} to 20 (max 100) in
 * the service.
 */
public record ExpenseListQuery(
        String scope,
        String status,
        String employeeId,
        Integer page,
        Integer pageSize) {

    /** Pre-filter callers keep the original four-field shape. */
    public ExpenseListQuery(String scope, String status, Integer page, Integer pageSize) {
        this(scope, status, null, page, pageSize);
    }
}
