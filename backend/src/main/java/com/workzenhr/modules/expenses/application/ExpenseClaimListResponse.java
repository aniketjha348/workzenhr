package com.workzenhr.modules.expenses.application;

import java.util.List;

/**
 * Payload of {@code GET /api/v1/tenant/expenses}: the TS service returns
 * {@code { rows, total, page, pageSize, stats }} and the route wraps it in the
 * shared {@code ok(...)} envelope.
 */
public record ExpenseClaimListResponse(
        List<ExpenseClaimDTO> rows,
        long total,
        int page,
        int pageSize,
        ExpenseStats stats) {

    public ExpenseClaimListResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
