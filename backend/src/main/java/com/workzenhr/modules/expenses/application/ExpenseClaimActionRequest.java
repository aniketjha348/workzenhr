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
 *
 * <p>Issue #115 added the finance hand-off fields, honoured only on
 * {@code reimburse}: {@code includeInPayroll} and {@code payrollMonth}
 * ({@code YYYY-MM}). Payroll never consumed them, so the server now rejects
 * {@code includeInPayroll=true} (422) instead of storing a promise it cannot
 * keep. The fields stay on the record for wire compatibility and historical
 * rows keep their stored values (read-only in the DTO).
 */
public record ExpenseClaimActionRequest(
        @NotBlank @Pattern(regexp = "submit|approve|reject|reimburse",
                message = "Unknown expense claim action") String action,
        @Size(max = 300) String reviewNote,
        Boolean includeInPayroll,
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Expected a YYYY-MM payroll month")
        String payrollMonth) {

    /** Pre-payroll callers keep the original two-field shape. */
    public ExpenseClaimActionRequest(String action, String reviewNote) {
        this(action, reviewNote, null, null);
    }
}
