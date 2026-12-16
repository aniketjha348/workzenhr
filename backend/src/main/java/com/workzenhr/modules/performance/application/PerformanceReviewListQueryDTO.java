package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code ReviewListQuerySchema} (validators/review.schema.ts); defaults mirror the zod defaults. */
public record PerformanceReviewListQueryDTO(
        @Pattern(regexp = "mine|pending|all") String scope,
        @Size(max = 80) String cycle,
        @Pattern(regexp = "DRAFT|IN_PROGRESS|SUBMITTED|ACKNOWLEDGED") String status,
        @Min(1) int page,
        @Min(1) @Max(100) int pageSize
) {
}
