package com.workzenhr.modules.expenses.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port of {@code ExpenseClaimDTO} in {@code src/modules/expenses/types.ts}
 * (produced by {@code toExpenseClaimDTO} in TS). {@code expenseDate} stays a
 * {@code YYYY-MM-DD} string, as in the TS DTO and the Prisma column;
 * {@code amount} (TS {@code number}) becomes {@link BigDecimal} money.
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
        Integer nextLevel) {

    /** Claim row without chain progress (lists, create, final decisions). */
    public ExpenseClaimDTO(String id, String employeeId, String employeeName, String employeeCode,
                           String title, String category, String expenseDate, BigDecimal amount,
                           String description, String receiptName, String status, String approverEmail,
                           String reviewNote, Instant decidedAt, Instant reimbursedAt, Instant createdAt) {
        this(id, employeeId, employeeName, employeeCode, title, category, expenseDate, amount,
                description, receiptName, status, approverEmail, reviewNote, decidedAt, reimbursedAt,
                createdAt, null, null);
    }
}
