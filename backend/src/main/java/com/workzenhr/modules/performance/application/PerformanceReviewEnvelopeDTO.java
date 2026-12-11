package com.workzenhr.modules.performance.application;

/** TS POST/PATCH /performance/reviews responses wrap the review as {@code { review }}. */
public record PerformanceReviewEnvelopeDTO(
        PerformanceReviewDTO review
) {
}
