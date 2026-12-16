package com.workzenhr.modules.expenses.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code ExpenseActionSchema} in
 * {@code validators/expense-claim.schema.ts} ({@code PATCH /expenses/{id}} body).
 *
 * <p>{@code action} is one of {@code submit | approve | reject | reimburse};
 * {@code reviewNote} is at most 300 chars and is only persisted on
 * approve/reject decisions.
 */
public record ExpenseClaimActionRequest(
        @NotBlank @Pattern(regexp = "submit|approve|reject|reimburse",
                message = "Unknown expense claim action") String action,
        @Size(max = 300) String reviewNote) {
}
