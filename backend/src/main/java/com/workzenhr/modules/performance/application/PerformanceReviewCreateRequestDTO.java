package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code ReviewCreateSchema} (validators/review.schema.ts).
 * The zod refine {@code periodEnd >= periodStart} has no record-level
 * equivalent here and must be enforced by the service implementation
 * (throw {@code BusinessException}).
 */
public record PerformanceReviewCreateRequestDTO(
        @NotBlank @Size(min = 1) String employeeId,
        @Size(min = 1) String reviewerId,
        @NotBlank @Size(min = 2, max = 80) String cycleName,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "periodStart must be YYYY-MM-DD") String periodStart,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "periodEnd must be YYYY-MM-DD") String periodEnd,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "dueDate must be YYYY-MM-DD") String dueDate
) {
}
