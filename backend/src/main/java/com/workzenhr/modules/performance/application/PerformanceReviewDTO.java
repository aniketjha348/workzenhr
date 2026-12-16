package com.workzenhr.modules.performance.application;

/** Port of {@code PerformanceReviewDTO} in {@code types.ts}. */
public record PerformanceReviewDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String reviewerId,
        String reviewerName,
        String cycleName,
        String periodStart,
        String periodEnd,
        String status,
        String dueDate,
        ReviewRatingsDTO ratings,
        Double overallRating,
        String strengths,
        String improvements,
        String employeeComment,
        String submittedAt,
        String acknowledgedAt
) {
}
