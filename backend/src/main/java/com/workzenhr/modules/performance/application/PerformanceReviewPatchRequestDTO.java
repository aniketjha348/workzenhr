package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code ReviewPatchSchema} (validators/review.schema.ts). */
public record PerformanceReviewPatchRequestDTO(
        @Valid ReviewRatingsDTO ratings,
        @DecimalMin("1") @DecimalMax("5") Double overallRating,
        @Size(max = 4000) String strengths,
        @Size(max = 4000) String improvements,
        @Size(max = 2000) String employeeComment,
        @Pattern(regexp = "submit|acknowledge") String action
) {
}
