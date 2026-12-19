package com.workzenhr.modules.expenses.application;

import java.math.BigDecimal;

/**
 * Entry-time policy facts for one prospective claim (issue #115).
 *
 * <p>{@code monthlySpent}/{@code annualSpent} are the caller's already
 * committed claims (SUBMITTED, APPROVED, REIMBURSED) for that category in the
 * workspace business month/year. Limits are null when uncapped. The frontend
 * turns these numbers into the inline "exceeds the monthly limit" warning and
 * into the receipt-required hint; the backend only enforces the receipt gate
 * on submit (over-limit claims are warned, never rejected at approval).
 */
public record ExpensePolicyCheckResponse(
        String category,
        BigDecimal amount,
        BigDecimal monthlyLimit,
        BigDecimal monthlySpent,
        BigDecimal annualLimit,
        BigDecimal annualSpent,
        boolean receiptRequired) {
}
