package com.workzenhr.modules.expenses.application;

/**
 * Wrapper for the single-claim TS responses: POST returns {@code { claim }}
 * with status 201, GET/PATCH by id return {@code { claim }} with status 200.
 */
public record ExpenseClaimResponse(ExpenseClaimDTO claim) {
}
