package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Port of {@code GoalCreateSchema} (validators/goal.schema.ts). */
public record GoalCreateRequestDTO(
        @Size(min = 1) String employeeId,
        @NotBlank @Size(min = 3, max = 160) String title,
        @Size(max = 2000) String description,
        @NotBlank @Size(min = 1, max = 80) String metric,
        @NotNull @Positive Double targetValue,
        @DecimalMin("0") Double currentValue,
        @Size(max = 20) String unit,
        @NotBlank @Pattern(regexp = "^Q[1-4] \\d{4}$", message = "quarter must look like 'Q1 2026'") String quarter,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "dueDate must be YYYY-MM-DD") String dueDate,
        @Size(max = 255) String parentGoalId,
        @Min(1) @Max(100) Integer weight,
        @Pattern(regexp = "COMPANY|DEPARTMENT|INDIVIDUAL",
                message = "alignmentLevel must be COMPANY, DEPARTMENT or INDIVIDUAL") String alignmentLevel
) {
}
