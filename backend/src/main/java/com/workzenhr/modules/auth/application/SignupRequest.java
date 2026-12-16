package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Self-serve signup body (visitor provisions a workspace + owner account) —
 * mirrors TS {@code SignupSchema} ({@code validators/auth.schema.ts}).
 * Password-strength enforcement stays a service concern in TS
 * ({@code assertPasswordStrength}); only length/shape checks live here.
 * {@code industry} and {@code companySize} are optional.
 */
public record SignupRequest(
        @NotBlank @Size(min = 2, max = 80) String orgName,
        @NotBlank @Size(min = 3, max = 30) String slug,
        @NotBlank @Size(min = 2, max = 80) String name,
        @Email @NotBlank @Size(max = 120) String email,
        @NotBlank @Size(min = 8, max = 72) String password,
        @NotBlank @Size(min = 2, max = 30) String planKey,
        @Size(max = 60) String industry,
        @Size(max = 30) String companySize
) {
}
