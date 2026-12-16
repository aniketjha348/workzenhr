package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Category ratings 1-5. Port of the {@code ratings} object in
 * {@code ReviewPatchSchema} (validators/review.schema.ts); persisted as JSON
 * text on {@code PerformanceReview.ratings}.
 */
public record ReviewRatingsDTO(
        @Min(1) @Max(5) Integer delivery,
        @Min(1) @Max(5) Integer quality,
        @Min(1) @Max(5) Integer collaboration,
        @Min(1) @Max(5) Integer ownership,
        @Min(1) @Max(5) Integer communication
) {
}
