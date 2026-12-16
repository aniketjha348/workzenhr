package com.workzenhr.modules.expenses.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Port of {@code ExpenseCreateSchema} in
 * {@code validators/expense-claim.schema.ts} ({@code POST /expenses} body).
 *
 * <p>Rules carried over: title 3-120 chars; category one of the expense
 * categories (optional, defaults to {@code OTHER} in the service);
 * {@code expenseDate} strict {@code YYYY-MM-DD}; amount positive, at most
 * 1,000,000 with at most 2 decimal places (no sub-paise rounding); description
 * at most 500 chars; receipt name at most 200 chars; {@code submit=false}
 * keeps the claim a draft (any other/absent value submits it).
 *
 * <p>The 90-day expense-date window ({@code [today-90d, today]}) is a business
 * rule checked by the service, not by these annotations.
 */
public record CreateExpenseClaimRequest(
        @NotBlank @Size(min = 3, max = 120) String title,
        @Pattern(regexp = "TRAVEL|LOCAL_TRAVEL|FOOD|STATIONERY|TRAINING|TEAM|OTHER",
                message = "Unknown expense category") String category,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$",
                message = "Expected YYYY-MM-DD") String expenseDate,
        @NotNull @Positive @DecimalMax(value = "1000000", inclusive = true)
        @Digits(integer = 7, fraction = 2,
                message = "Amount must have at most 2 decimal places (paise)") BigDecimal amount,
        @Size(max = 500) String description,
        @Size(max = 200) String receiptName,
        Boolean submit) {
}
