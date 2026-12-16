package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Rehire payload (V15): creates a NEW employee record for the same person
 * as an EXITED source record, linked via {@code previousEmploymentId}.
 * Identity/statutory fields are copied from the source; the fields below
 * override the copy when present. {@code createLogin} mirrors the create
 * endpoint (the source login still points at the exited record, so a new
 * login with the same email is rejected as a duplicate).
 */
public record RehireRequest(
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String joiningDate,
        @Email @Size(max = 120) String email,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String designationId,
        @Size(max = 64) String managerId,
        @Size(max = 64) String locationId,
        String employmentType,
        @Min(1) @Max(24) Integer probationMonths,
        Boolean createLogin,
        @Size(max = 72) String loginPassword,
        String loginRole) {
}
