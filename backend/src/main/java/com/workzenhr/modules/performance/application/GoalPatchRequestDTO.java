package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;

/** Port of {@code GoalPatchSchema} (validators/goal.schema.ts). */
public record GoalPatchRequestDTO(
        @DecimalMin("0") Double currentValue,
        @Pattern(regexp = "ON_TRACK|AT_RISK|BEHIND|COMPLETED") String status
) {
}
