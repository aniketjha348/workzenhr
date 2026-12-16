package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/** Port of {@code GoalListQuerySchema} (validators/goal.schema.ts); defaults mirror the zod defaults. */
public record GoalListQueryDTO(
        @Pattern(regexp = "mine|all") String scope,
        @Pattern(regexp = "^Q[1-4] \\d{4}$", message = "quarter must look like 'Q1 2026'") String quarter,
        @Min(1) int page,
        @Min(1) @Max(100) int pageSize
) {
}
