package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code TaskPatchSchema} in {@code validators/task.schema.ts}.
 * All fields optional (PATCH semantics); null description/dueDate/assigneeEmail/
 * note clears the field, matching the TS {@code .nullable()} fields.
 *
 * <p>V14 completion gate: marking a task DONE while its {@code dependsOnTaskId}
 * prerequisite is open is refused unless {@code overrideCompletionGate} is true
 * AND {@code completionOverrideReason} is non-blank (the endpoint already
 * requires {@code lifecycle:manage}; the reason is the audit trail).</p>
 */
public record TaskPatchRequestDto(
        @Pattern(regexp = "PENDING|IN_PROGRESS|DONE|BLOCKED") String status,
        @Size(min = 1, max = 160) String title,
        @Size(max = 500) String description,
        @Pattern(regexp = "HR|IT|ADMIN|FINANCE|MANAGER") String category,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String dueDate,
        @Email @Size(max = 120) String assigneeEmail,
        @Size(max = 500) String note,
        @Size(max = 64) String dependsOnTaskId,
        Boolean mandatory,
        @Min(0) @Max(365) Integer remindBeforeDays,
        Boolean overrideCompletionGate,
        @Size(max = 1000) String completionOverrideReason) {

    /** Legacy arity (pre-V14). */
    public TaskPatchRequestDto(String status, String title, String description, String category,
                               String dueDate, String assigneeEmail, String note) {
        this(status, title, description, category, dueDate, assigneeEmail, note,
                null, null, null, null, null);
    }
}
