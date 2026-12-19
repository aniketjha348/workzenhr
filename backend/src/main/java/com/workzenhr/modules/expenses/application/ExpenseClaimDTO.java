package com.workzenhr.modules.expenses.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port of {@code ExpenseClaimDTO} in {@code src/modules/expenses/types.ts}
 * (produced by {@code toExpenseClaimDTO} in TS). {@code expenseDate} stays a
 * {@code YYYY-MM-DD} string, as in the TS DTO and the Prisma column;
 * {@code amount} (TS {@code number}) becomes {@link BigDecimal} money.
 *
 * <p>Issue #115 adds the receipt metadata ({@code hasReceipt} instead of
 * exposing the storage key), the workflow timeline entry point
 * ({@code submittedAt}) and the finance hand-off
 * ({@code includeInPayroll}, {@code payrollMonth}).
 */
public record ExpenseClaimDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String title,
        String category,
        String expenseDate,
        BigDecimal amount,
        String description,
        String receiptName,
        String status,
        String approverEmail,
        String reviewNote,
        Instant decidedAt,
        Instant reimbursedAt,
        Instant createdAt,
        Boolean pendingApproval,
        Integer nextLevel,
        Instant submittedAt,
        Boolean hasReceipt,
        String receiptMime,
        Long receiptSize,
        Boolean includeInPayroll,
        String payrollMonth) {
}
