package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Record a candidate submission (HR-side recording of what the candidate
 * submitted through their invite link — the public token endpoint is a
 * future frontend integration point). Non-null fields update the record.
 * When {@code inviteToken} is supplied it must match the stored hash
 * (403 otherwise). On a resubmit after HR flagged fields,
 * {@code updatedFields} names the corrected fields and
 * {@code candidateResponse} is stored on each matching OPEN review.
 * Bank/PAN full values are accepted here and only last-4s leave via DTOs.
 */
public record PreboardingSubmitRequestDto(
        @Size(max = 255) String inviteToken,
        @Size(max = 255) String firstName,
        @Size(max = 255) String lastName,
        @Email @Size(max = 255) String email,
        @Size(max = 64) String phone,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String dateOfBirth,
        @Size(max = 32) String gender,
        @Size(max = 512) String address,
        @Size(max = 128) String city,
        @Size(max = 128) String state,
        @Size(max = 32) String pincode,
        @Size(max = 255) String emergencyContactName,
        @Size(max = 64) String emergencyContactPhone,
        @Size(max = 255) String departmentId,
        @Size(max = 64) String designationId,
        @Size(max = 64) String managerId,
        @Size(max = 64) String locationId,
        @Pattern(regexp = "FULL_TIME|PART_TIME|CONTRACT|INTERN") String employmentType,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String joiningDate,
        @DecimalMin("0") BigDecimal salaryMonthly,
        @Size(max = 255) String bankName,
        @Size(max = 64) String bankAccountNumber,
        @Size(max = 32) String ifscCode,
        @Size(max = 32) String pan,
        @Size(max = 32) String uan,
        @Size(max = 32) String esiNumber,
        @Size(max = 64) String pfNumber,
        @Pattern(regexp = "NOT_STARTED|CONSENTED|IN_PROGRESS|CLEAR|FLAG") String bgvStatus,
        @Size(max = 50) List<String> updatedFields,
        @Size(max = 1000) String candidateResponse) {
}
