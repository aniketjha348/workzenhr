package com.workzenhr.modules.expenses.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/**
 * Upsert body for one category policy ({@code PUT /expenses/policies/{category}}).
 *
 * <p>Null limits clear the cap for that period. Amounts are non-negative, at
 * most 1,000,000 (the claim cap) and carry at most 2 decimal places; a
 * monthly limit above the annual limit is rejected by the service.
 */
public record ExpensePolicyUpsertRequest(
        @PositiveOrZero @DecimalMax(value = "1000000", inclusive = true)
        @Digits(integer = 7, fraction = 2, message = "Limit must have at most 2 decimal places (paise)")
        BigDecimal monthlyLimit,
        @PositiveOrZero @DecimalMax(value = "1000000", inclusive = true)
        @Digits(integer = 7, fraction = 2, message = "Limit must have at most 2 decimal places (paise)")
        BigDecimal annualLimit,
        Boolean receiptRequired) {
}
