package com.workzenhr.modules.expenses.application;

import java.math.BigDecimal;

/**
 * Port of {@code ExpenseStats} in {@code src/modules/expenses/types.ts}.
 *
 * <pThe {@code my*} fields are always present. The {@code all*} fields mirror
 * the optional TS fields: they are {@code null} unless the caller may read the
 * workspace scope ({@code expenses:read_all} or {@code expenses:approve}).
 */
public record ExpenseStats(
        long myPending,
        BigDecimal myPendingAmount,
        BigDecimal myApprovedAmount,
        BigDecimal myReimbursedAmount,
        Long allPending,
        BigDecimal allPendingAmount,
        BigDecimal allApprovedAmount,
        Long allSubmittedCount,
        BigDecimal allReimbursedAmount) {
}
