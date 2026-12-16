package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Foundation hook: create the {@code Employee} record from a VERIFIED
 * preboarding submission (lifecycle-owned). Mirrors {@link CandidateHirePort}:
 * the port is dependency-free (plain primitives) and its adapter belongs to
 * the employees module (integration point — not implemented in this slice;
 * {@code PreboardingServiceImpl.convert} reports an honest 503 until an
 * employees-side adapter registers, exactly like the candidate hire path).
 *
 * <p>The adapter runs in the caller's transaction. It must honour the seat
 * check and duplicate-email rules the same way {@code CandidateHireAdapter}
 * does, and must map the sensitive fields (bank account, PAN, UAN...) onto
 * the employee record including their last-4 display columns.</p>
 */
public interface PreboardingHirePort {

    /**
     * Creates an employee for the verified preboarding record.
     *
     * @param notice primitive payload of the verified submission
     * @return the new employee id, or {@link Optional#empty()} when the
     *         adapter could not create the record (never {@code null})
     */
    Optional<String> hireFromPreboarding(PreboardingHireNotice notice);

    /**
     * Primitive payload for a preboarding hire. Field names mirror the
     * employees-owned {@code Employee} entity so the adapter mapping is 1:1.
     */
    record PreboardingHireNotice(
            String tenantId,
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
            String managerId,
            String locationId,
            String employmentType,
            String joiningDate,
            BigDecimal salaryMonthly,
            String bankName,
            String bankAccountNumber,
            String ifscCode,
            String pan,
            String uan,
            String esiNumber,
            String pfNumber) {
    }
}
