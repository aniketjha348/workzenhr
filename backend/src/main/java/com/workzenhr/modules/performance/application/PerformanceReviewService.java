package com.workzenhr.modules.performance.application;

/**
 * Port of the review operations split across
 * services/review-query.service.server.ts ({@code listReviews}),
 * services/review-create.service.server.ts ({@code createReview}) and
 * services/review-patch.service.server.ts ({@code patchReview}):
 * scope visibility, duplicate-cycle guard, reviewer/employee lifecycle
 * guards (EMPTY_REVIEW on submit, comment window restricted to SUBMITTED,
 * acknowledge), tenant audits.
 */
public interface PerformanceReviewService {

    PerformanceReviewListResponseDTO listReviews(ReviewActorContext ctx, PerformanceReviewListQueryDTO query);

    PerformanceReviewDTO createReview(ReviewActorContext ctx, PerformanceReviewCreateRequestDTO body);

    PerformanceReviewDTO patchReview(ReviewActorContext ctx, String id, PerformanceReviewPatchRequestDTO body);
}
