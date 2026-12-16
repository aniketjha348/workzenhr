package com.workzenhr.modules.performance.application;

import com.workzenhr.modules.performance.domain.PerformanceReview;
import com.workzenhr.modules.performance.infrastructure.PerformanceReviewRepository;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Scope dispatch for the review list, extracted verbatim from
 * {@code PerformanceReviewServiceImpl.listReviews} (same repository calls,
 * permission checks and empty-page outcomes). Cases the facade answered
 * with an empty DTO page return an empty page here; the facade maps both
 * shapes to the identical response DTO.
 */
final class PerformanceReviewListQueries {

    private static final String PERM_READ_ALL = "performance:read_all";
    private static final String PERM_WRITE = "performance:write";

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    private static final String STATUS_SUBMITTED = "SUBMITTED";
    private static final String STATUS_ACKNOWLEDGED = "ACKNOWLEDGED";
    private static final List<String> DRAFT_LIKE = List.of(STATUS_DRAFT, STATUS_IN_PROGRESS);
    private static final List<String> VISIBLE_TO_EMPLOYEE = List.of(STATUS_SUBMITTED, STATUS_ACKNOWLEDGED);

    private final PerformanceReviewRepository reviewRepository;

    PerformanceReviewListQueries(PerformanceReviewRepository reviewRepository) {
        this.reviewRepository = reviewRepository;
    }

    Page<PerformanceReview> find(ReviewActorContext ctx, String tenantId, String scope,
                                 String cycle, String status, PageRequest pageable) {
        Page<PerformanceReview> result;

        if ("pending".equals(scope)) {
            if (!PerformanceReviewSupport.hasPermission(ctx, PERM_WRITE)) {
                throw PerformanceReviewSupport.forbidden(
                        "You do not have permission to view pending reviews.");
            }
            if (PerformanceReviewSupport.isBlank(ctx.employeeId())) {
                return emptyPage(pageable);
            }
            // Only draft-like reviews are pending work; a SUBMITTED /
            // ACKNOWLEDGED filter widens back to the draft-like pair (TS).
            boolean draftLikeFilter = status != null && DRAFT_LIKE.contains(status);
            if (cycle != null) {
                result = draftLikeFilter
                        ? reviewRepository.findByTenantIdAndCycleNameAndReviewerIdAndStatus(
                                tenantId, cycle, ctx.employeeId(), status, pageable)
                        : reviewRepository.findByTenantIdAndCycleNameAndReviewerIdAndStatusIn(
                                tenantId, cycle, ctx.employeeId(), DRAFT_LIKE, pageable);
            } else if (draftLikeFilter) {
                result = reviewRepository.findByTenantIdAndReviewerIdAndStatus(
                        tenantId, ctx.employeeId(), status, pageable);
            } else {
                result = reviewRepository.findByTenantIdAndReviewerIdAndStatusIn(
                        tenantId, ctx.employeeId(), DRAFT_LIKE, pageable);
            }
        } else if ("all".equals(scope)) {
            if (!PerformanceReviewSupport.hasPermission(ctx, PERM_READ_ALL)) {
                throw PerformanceReviewSupport.forbidden(
                        "You do not have permission to view all reviews.");
            }
            if (cycle != null && status != null) {
                result = reviewRepository.findByTenantIdAndCycleNameAndStatus(tenantId, cycle, status, pageable);
            } else if (cycle != null) {
                result = reviewRepository.findByTenantIdAndCycleName(tenantId, cycle, pageable);
            } else if (status != null) {
                result = reviewRepository.findByTenantIdAndStatus(tenantId, status, pageable);
            } else {
                result = reviewRepository.findByTenantId(tenantId, pageable);
            }
        } else {
            // mine — reviews about the caller.
            if (PerformanceReviewSupport.isBlank(ctx.employeeId())) {
                return emptyPage(pageable);
            }
            // Draft / in-progress reviews are the reviewer's working
            // papers: the reviewee only sees a review once submitted (TS).
            if (STATUS_DRAFT.equals(status) || STATUS_IN_PROGRESS.equals(status)) {
                return emptyPage(pageable);
            }
            if (cycle != null) {
                result = status != null
                        ? reviewRepository.findByTenantIdAndCycleNameAndEmployeeIdAndStatus(
                                tenantId, cycle, ctx.employeeId(), status, pageable)
                        : reviewRepository.findByTenantIdAndCycleNameAndEmployeeIdAndStatusIn(
                                tenantId, cycle, ctx.employeeId(), VISIBLE_TO_EMPLOYEE, pageable);
            } else if (status != null) {
                result = reviewRepository.findByTenantIdAndEmployeeIdAndStatus(
                        tenantId, ctx.employeeId(), status, pageable);
            } else {
                result = reviewRepository.findByTenantIdAndEmployeeIdAndStatusIn(
                        tenantId, ctx.employeeId(), VISIBLE_TO_EMPLOYEE, pageable);
            }
        }
        return result;
    }

    private static Page<PerformanceReview> emptyPage(PageRequest pageable) {
        return new PageImpl<>(List.of(), pageable, 0);
    }
}
