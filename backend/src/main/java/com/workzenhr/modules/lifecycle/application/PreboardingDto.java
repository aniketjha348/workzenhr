package com.workzenhr.modules.lifecycle.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Preboarding response row. Sensitive tax/bank identifiers are NEVER
 * returned in full — only the derived last-4 display values
 * ({@code bankAccountLast4}, {@code panLast4}); {@code status} is the
 * effective status (lazy EXPIRED past the invite expiry).
 */
public record PreboardingDto(
        String id,
        String candidateRef,
        String firstName,
        String lastName,
        String email,
        String phone,
        String dateOfBirth,
        String gender,
        String address,
        String city,
        String state,
        String country,
        String pincode,
        String emergencyContactName,
        String emergencyContactPhone,
        String departmentId,
        String designationId,
        String locationId,
        String employmentType,
        String joiningDate,
        BigDecimal salaryMonthly,
        String bankName,
        String bankAccountLast4,
        String ifscCode,
        String panLast4,
        String bgvStatus,
        String status,
        String hrPartner,
        String linkedEmployeeId,
        Instant inviteExpiresAt,
        Instant submittedAt,
        Instant verifiedAt,
        String verifiedBy,
        Instant convertedAt,
        long openReviewCount,
        Instant createdAt,
        Instant updatedAt) {
}
