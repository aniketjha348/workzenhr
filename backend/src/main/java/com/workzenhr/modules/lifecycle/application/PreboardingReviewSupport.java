package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.PreboardingFieldReview;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Field-review decisions for {@link PreboardingServiceImpl} (plain helper,
 * no persistence): the flaggable-field allowlist, OPEN-duplicate/resolve
 * gates, and construction/mutation of the review rows the facade saves.
 */
final class PreboardingReviewSupport {

    /** Payload fields HR may flag for correction. */
    static final Set<String> FLAGABLE_FIELDS = Set.of(
            "firstName", "lastName", "email", "phone", "dateOfBirth", "gender", "address", "city",
            "state", "pincode", "emergencyContactName", "emergencyContactPhone", "departmentId",
            "designationId", "managerId", "locationId", "employmentType", "joiningDate",
            "salaryMonthly", "bankName", "bankAccountNumber", "ifscCode", "pan", "uan",
            "esiNumber", "pfNumber", "bgvStatus");

    PreboardingReviewSupport() {
    }

    void assertSubmittedForFlag(PreboardingRecord record) {
        if (!"SUBMITTED".equals(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Fields can only be flagged on a SUBMITTED record (current status: "
                            + record.getStatus() + ").");
        }
    }

    void assertFlaggableField(PreboardingFlagFieldRequestDto body) {
        if (body == null || body.fieldName() == null || !FLAGABLE_FIELDS.contains(body.fieldName())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Field name is not a flaggable preboarding field.");
        }
    }

    void assertNoOpenDuplicate(String fieldName, List<PreboardingFieldReview> open) {
        if (open != null) {
            for (PreboardingFieldReview existing : open) {
                if (existing != null && fieldName.equals(existing.getFieldName())) {
                    throw new BusinessException(ErrorCodes.CONFLICT, 409,
                            "Field '" + fieldName + "' already has an OPEN review.");
                }
            }
        }
    }

    PreboardingFieldReview newOpenReview(String tenantId, String preboardingId, String fieldName,
                                         String comment, String raisedBy) {
        PreboardingFieldReview review = new PreboardingFieldReview();
        review.setTenantId(tenantId);
        review.setPreboardingId(preboardingId);
        review.setFieldName(fieldName);
        review.setComment(comment);
        review.setStatus("OPEN");
        review.setRaisedBy(raisedBy);
        review.setRaisedAt(Instant.now());
        return review;
    }

    void assertOpen(PreboardingFieldReview review) {
        if (!"OPEN".equals(review.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only an OPEN review can be resolved (current status: " + review.getStatus() + ").");
        }
    }

    void applyResolution(PreboardingFieldReview review, String resolvedBy, String comment) {
        review.setStatus("RESOLVED");
        review.setResolvedBy(resolvedBy);
        review.setResolvedAt(Instant.now());
        if (comment != null) {
            review.setResolutionNote(comment);
        }
    }

    /** Resubmit carries a candidate response usable on OPEN reviews when this holds. */
    boolean carriesCandidateResponse(PreboardingSubmitRequestDto body) {
        return body != null && body.updatedFields() != null && !body.updatedFields().isEmpty()
                && body.candidateResponse() != null;
    }

    /** OPEN reviews corrected by this resubmit (null-tolerant, order-preserving). */
    List<PreboardingFieldReview> matchingOpenReviews(List<PreboardingFieldReview> open,
                                                       List<String> updatedFields) {
        List<PreboardingFieldReview> matching = new ArrayList<>();
        if (open != null) {
            for (PreboardingFieldReview review : open) {
                if (review != null && updatedFields.contains(review.getFieldName())) {
                    matching.add(review);
                }
            }
        }
        return matching;
    }
}
