package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.PreboardingFieldReview;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * View/masking decisions for {@link PreboardingServiceImpl} (plain helper,
 * no persistence): lazy-expiry status derivation (pure from record+now),
 * DTO/public-view mapping with bank/PAN shown as last-4 only, submit-payload
 * application (including last-4 derivation), and invite-token gating for the
 * public candidate paths. The nested public record type stays on the facade
 * (controller contract); this helper only constructs it.
 */
final class PreboardingViewSupport {

    PreboardingViewSupport() {
    }

    /** Effective status with lazy expiry (INVITED/SUBMITTED past invite expiry reads EXPIRED). */
    String effectiveStatus(PreboardingRecord record, Instant now) {
        if (record == null) {
            return null;
        }
        if (("INVITED".equals(record.getStatus()) || "SUBMITTED".equals(record.getStatus()))
                && record.getInviteExpiresAt() != null && record.getInviteExpiresAt().isBefore(now)) {
            return "EXPIRED";
        }
        return record.getStatus();
    }

    PreboardingDto toDTO(PreboardingRecord r, long openReviewCount) {
        return new PreboardingDto(
                r.getId(), r.getCandidateRef(), r.getFirstName(), r.getLastName(), r.getEmail(), r.getPhone(),
                r.getDateOfBirth(), r.getGender(), r.getAddress(), r.getCity(), r.getState(), r.getCountry(),
                r.getPincode(), r.getEmergencyContactName(), r.getEmergencyContactPhone(), r.getDepartmentId(),
                r.getDesignationId(), r.getLocationId(), r.getEmploymentType(), r.getJoiningDate(),
                r.getSalaryMonthly(), r.getBankName(), r.getBankAccountLast4(), r.getIfscCode(), r.getPanLast4(),
                r.getBgvStatus(), effectiveStatus(r, Instant.now()), r.getHrPartner(), r.getLinkedEmployeeId(),
                r.getInviteExpiresAt(), r.getSubmittedAt(), r.getVerifiedAt(), r.getVerifiedBy(),
                r.getConvertedAt(), openReviewCount, r.getCreatedAt(), r.getUpdatedAt());
    }

    FieldReviewDto toReviewDTO(PreboardingFieldReview r) {
        return new FieldReviewDto(
                r.getId(), r.getPreboardingId(), r.getFieldName(), r.getComment(), r.getStatus(),
                r.getCandidateResponse(), r.getResolutionNote(), r.getRaisedBy(), r.getRaisedAt(),
                r.getResolvedBy(), r.getResolvedAt(), r.getCreatedAt(), r.getUpdatedAt());
    }

    PreboardingServiceImpl.PublicPreboardingView toPublicView(PreboardingRecord record) {
        return toPublicView(record, List.of());
    }

    PreboardingServiceImpl.PublicPreboardingView toPublicView(PreboardingRecord record, List<PreboardingFieldReview> reviews) {
        List<PublicFieldReviewDto> reviewDtos = new ArrayList<>();
        if (reviews != null) {
            for (PreboardingFieldReview review : reviews) {
                if (review != null) {
                    reviewDtos.add(new PublicFieldReviewDto(
                            review.getFieldName(), review.getComment(), review.getStatus()));
                }
            }
        }
        return new PreboardingServiceImpl.PublicPreboardingView(
                record.getFirstName(), record.getLastName(), record.getEmail(), record.getPhone(),
                record.getDateOfBirth(), record.getGender(), record.getAddress(), record.getCity(),
                record.getState(), record.getCountry(), record.getPincode(),
                record.getEmergencyContactName(), record.getEmergencyContactPhone(),
                record.getEmploymentType(), record.getJoiningDate(), record.getSalaryMonthly(),
                record.getBankName(), record.getBankAccountLast4(), record.getIfscCode(),
                record.getPanLast4(),
                effectiveStatus(record, Instant.now()), record.getInviteExpiresAt(), record.getSubmittedAt(),
                reviewDtos);
    }

    String last4(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() >= 4 ? trimmed.substring(trimmed.length() - 4) : trimmed;
    }

    /** Public path: header token REQUIRED — blank/mismatched answers 403. */
    void verifyRequiredInviteToken(PreboardingRecord record, String rawToken) {
        if (rawToken == null || rawToken.isBlank()
                || !PreboardingInviteTokens.matches(rawToken, record.getInviteTokenHash())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Invite token is missing or does not match this preboarding record.");
        }
    }

    /** HR path: a supplied invite token is verified when present (403 on mismatch). */
    void verifySuppliedInviteToken(PreboardingRecord record, String suppliedToken) {
        if (suppliedToken != null && !suppliedToken.isBlank()
                && !PreboardingInviteTokens.matches(suppliedToken, record.getInviteTokenHash())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Invite token does not match this preboarding record.");
        }
    }

    /** Copy of the submit body carrying the verified header token (null body => token-only body). */
    PreboardingSubmitRequestDto withInviteToken(PreboardingSubmitRequestDto body, String rawToken) {
        if (body == null) {
            return new PreboardingSubmitRequestDto(
                    rawToken, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null);
        }
        return new PreboardingSubmitRequestDto(
                rawToken, body.firstName(), body.lastName(), body.email(), body.phone(), body.dateOfBirth(),
                body.gender(), body.address(), body.city(), body.state(), body.pincode(),
                body.emergencyContactName(), body.emergencyContactPhone(), body.departmentId(),
                body.designationId(), body.managerId(), body.locationId(), body.employmentType(),
                body.joiningDate(), body.salaryMonthly(), body.bankName(), body.bankAccountNumber(),
                body.ifscCode(), body.pan(), body.uan(), body.esiNumber(), body.pfNumber(), body.bgvStatus(),
                body.updatedFields(), body.candidateResponse());
    }

    /** Apply the non-null submit payload fields onto the record (bank/PAN also derive their last-4). */
    void applySubmitPayload(PreboardingRecord record, PreboardingSubmitRequestDto body) {
        if (body.firstName() != null) record.setFirstName(body.firstName());
        if (body.lastName() != null) record.setLastName(body.lastName());
        if (body.email() != null) record.setEmail(body.email());
        if (body.phone() != null) record.setPhone(body.phone());
        if (body.dateOfBirth() != null) record.setDateOfBirth(body.dateOfBirth());
        if (body.gender() != null) record.setGender(body.gender());
        if (body.address() != null) record.setAddress(body.address());
        if (body.city() != null) record.setCity(body.city());
        if (body.state() != null) record.setState(body.state());
        if (body.pincode() != null) record.setPincode(body.pincode());
        if (body.emergencyContactName() != null) record.setEmergencyContactName(body.emergencyContactName());
        if (body.emergencyContactPhone() != null) record.setEmergencyContactPhone(body.emergencyContactPhone());
        if (body.departmentId() != null) record.setDepartmentId(body.departmentId());
        if (body.designationId() != null) record.setDesignationId(body.designationId());
        if (body.managerId() != null) record.setManagerId(body.managerId());
        if (body.locationId() != null) record.setLocationId(body.locationId());
        if (body.employmentType() != null) record.setEmploymentType(body.employmentType());
        if (body.joiningDate() != null) record.setJoiningDate(body.joiningDate());
        if (body.salaryMonthly() != null) record.setSalaryMonthly(body.salaryMonthly());
        if (body.bankName() != null) record.setBankName(body.bankName());
        if (body.bankAccountNumber() != null) {
            record.setBankAccountNumber(body.bankAccountNumber());
            record.setBankAccountLast4(last4(body.bankAccountNumber()));
        }
        if (body.ifscCode() != null) record.setIfscCode(body.ifscCode());
        if (body.pan() != null) {
            record.setPan(body.pan());
            record.setPanLast4(last4(body.pan()));
        }
        if (body.uan() != null) record.setUan(body.uan());
        if (body.esiNumber() != null) record.setEsiNumber(body.esiNumber());
        if (body.pfNumber() != null) record.setPfNumber(body.pfNumber());
        if (body.bgvStatus() != null) record.setBgvStatus(body.bgvStatus());
    }
}
