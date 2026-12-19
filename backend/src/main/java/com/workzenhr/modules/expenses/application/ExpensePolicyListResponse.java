package com.workzenhr.modules.expenses.application;

import java.util.List;

/** Every expense category in canonical order, configured or defaulted. */
public record ExpensePolicyListResponse(List<ExpensePolicyDTO> rows) {
}
