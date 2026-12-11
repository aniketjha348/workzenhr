package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * TDS challans tab payload: the register rows plus summed totals
 * ({@code GET /tds-challans}).
 */
public record TdsChallansListResponse(List<TdsChallanResponse> rows, TdsChallanTotals totals) {

    /** Register stat cards. */
    public record TdsChallanTotals(BigDecimal tds, BigDecimal interest, BigDecimal fee) {
    }
}
