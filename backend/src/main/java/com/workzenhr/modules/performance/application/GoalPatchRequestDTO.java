package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code GoalPatchSchema} (validators/goal.schema.ts) + V65 alignment fields. */
public record GoalPatchRequestDTO(
        @DecimalMin("0") Double currentValue,
        @Pattern(regexp = "ON_TRACK|AT_RISK|BEHIND|COMPLETED") String status,
        @Size(max = 255) String parentGoalId,
        @Min(1) @Max(100) Integer weight,
        @Pattern(regexp = "COMPANY|DEPARTMENT|INDIVIDUAL",
                message = "alignmentLevel must be COMPANY, DEPARTMENT or INDIVIDUAL") String alignmentLevel
) {
}
