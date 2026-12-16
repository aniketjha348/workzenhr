package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code TaskCreateSchema} in {@code validators/task.schema.ts}. */
public record TaskCreateRequestDto(
        @NotBlank @Size(min = 1, max = 64) String employeeId,
        @Pattern(regexp = "ONBOARDING|EXIT") String kind,
        @NotBlank @Size(min = 1, max = 160) String title,
        @Size(max = 500) String description,
        @Pattern(regexp = "HR|IT|ADMIN|FINANCE|MANAGER") String category,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String dueDate,
        @Email @Size(max = 120) String assigneeEmail,
        @Pattern(regexp = "PENDING|IN_PROGRESS|DONE|BLOCKED") String status,
        @Size(max = 64) String templateId,
        @Size(max = 64) String dependsOnTaskId,
        Boolean mandatory,
        @Min(0) @Max(365) Integer remindBeforeDays) {

    /** Legacy arity (pre-V14). */
    public TaskCreateRequestDto(String employeeId, String kind, String title, String description,
                                String category, String dueDate, String assigneeEmail, String status) {
        this(employeeId, kind, title, description, category, dueDate, assigneeEmail, status,
                null, null, null, null);
    }
}
