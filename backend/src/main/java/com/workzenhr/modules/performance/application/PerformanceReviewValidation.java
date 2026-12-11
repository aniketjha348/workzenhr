package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;

/**
 * Pure request-value validation for reviews, extracted verbatim from
 * {@code PerformanceReviewServiceImpl} (same checks, order, messages and
 * error codes). Persistence and the duplicate-cycle guard stay in the facade.
 */
final class PerformanceReviewValidation {

    private PerformanceReviewValidation() {
    }

    /** Normalised, validated create fields (see {@link #validateCreate}). */
    record ValidatedCreate(String employeeId, String reviewerId, String cycleName,
                           String periodStart, String periodEnd, String dueDate) {
    }

    /**
     * Create guards in their original order: employee present, cycle length,
     * period dates, {@code periodEnd >= periodStart} (string compare of
     * YYYY-MM-DD), due-date shape, reviewer ≠ employee.
     */
    static ValidatedCreate validateCreate(PerformanceReviewCreateRequestDTO body) {
        String employeeId = PerformanceReviewSupport.blankToNull(body.employeeId());
        if (employeeId == null) {
            throw PerformanceReviewSupport.validation("Employee is required.");
        }
        String cycleName = body.cycleName() == null ? "" : body.cycleName().trim();
        if (cycleName.length() < 2 || cycleName.length() > 80) {
            throw PerformanceReviewSupport.validation("Cycle name must be between 2 and 80 characters.");
        }
        // TS zod refine: periodEnd >= periodStart (string compare of
        // YYYY-MM-DD, which is chronological for this format). This runs
        // before any service-side guard in TS (route parsing), and first
        // here too.
        String periodStart = requireDate(body.periodStart(), "periodStart");
        String periodEnd = requireDate(body.periodEnd(), "periodEnd");
        if (body.periodEnd().compareTo(body.periodStart()) < 0) {
            throw PerformanceReviewSupport.validation("periodEnd must be on or after periodStart");
        }
        String dueDate = PerformanceReviewSupport.blankToNull(body.dueDate());
        if (dueDate != null && !dueDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw PerformanceReviewSupport.validation("dueDate must be YYYY-MM-DD");
        }

        String reviewerId = PerformanceReviewSupport.blankToNull(body.reviewerId());
        if (reviewerId != null && reviewerId.equals(employeeId)) {
            throw new BusinessException("REVIEWER_SAME_AS_EMPLOYEE", 422,
                    "The reviewer cannot be the employee being reviewed.");
        }
        return new ValidatedCreate(employeeId, reviewerId, cycleName, periodStart, periodEnd, dueDate);
    }

    static void validatePatchValues(PerformanceReviewPatchRequestDTO body) {
        if (body.overallRating() != null && (body.overallRating() < 1 || body.overallRating() > 5)) {
            throw PerformanceReviewSupport.validation("Overall rating must be between 1 and 5.");
        }
        if (body.ratings() != null) {
            for (Integer value : new Integer[]{
                    body.ratings().delivery(), body.ratings().quality(), body.ratings().collaboration(),
                    body.ratings().ownership(), body.ratings().communication()}) {
                if (value != null && (value < 1 || value > 5)) {
                    throw PerformanceReviewSupport.validation("Category ratings must be between 1 and 5.");
                }
            }
        }
        if (body.strengths() != null && body.strengths().trim().length() > 4000) {
            throw PerformanceReviewSupport.validation("Strengths must be at most 4000 characters.");
        }
        if (body.improvements() != null && body.improvements().trim().length() > 4000) {
            throw PerformanceReviewSupport.validation("Improvements must be at most 4000 characters.");
        }
        if (body.employeeComment() != null && body.employeeComment().trim().length() > 2000) {
            throw PerformanceReviewSupport.validation("Employee comment must be at most 2000 characters.");
        }
        if (body.action() != null && !"submit".equalsIgnoreCase(body.action().trim())
                && !"acknowledge".equalsIgnoreCase(body.action().trim())) {
            throw PerformanceReviewSupport.validation("Unknown review action: " + body.action());
        }
    }

    static String requireDate(String value, String field) {
        if (value == null || !value.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw PerformanceReviewSupport.validation(field + " must be YYYY-MM-DD");
        }
        return value;
    }
}
