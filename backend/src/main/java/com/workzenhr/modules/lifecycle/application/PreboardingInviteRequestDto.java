package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Invite a candidate to preboarding: mints an expiring invite token (raw
 * value returned once in the response; only its SHA-256 hash is stored).
 *
 * <p>The optional org/salary fields let a recruitment hire handoff carry the
 * job opening's placement into the preboarding record up front (department,
 * manager, employment type, joining date), so the candidate does not re-enter
 * what HR already knows. They are nullable for the plain invite flow and are
 * only stored when supplied.</p>
 */
public record PreboardingInviteRequestDto(
        @Size(max = 255) String candidateRef,
        @NotBlank @Size(max = 255) String firstName,
        @Size(max = 255) String lastName,
        @Email @Size(max = 255) String email,
        @Size(max = 64) String phone,
        @Email @Size(max = 255) String hrPartner,
        @Min(1) @Max(30) Integer expiresInDays,
        @Size(max = 255) String departmentId,
        @Size(max = 64) String designationId,
        @Size(max = 64) String managerId,
        @Size(max = 64) String locationId,
        @Pattern(regexp = "FULL_TIME|PART_TIME|CONTRACT|INTERN") String employmentType,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String joiningDate,
        @DecimalMin("0") BigDecimal salaryMonthly) {
}
