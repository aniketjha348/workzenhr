package com.workzenhr.modules.expenses.application;

/**
 * Payload of {@code DELETE /api/v1/tenant/expenses/{id}}: the TS route returns
 * {@code { ok: true }}.
 */
public record DeleteExpenseClaimResponse(boolean ok) {
}
