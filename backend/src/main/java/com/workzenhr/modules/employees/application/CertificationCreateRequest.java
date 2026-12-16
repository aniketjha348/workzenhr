package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Create payload for an employee certification row (V15 profile section). */
public record CertificationCreateRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 120) String issuer,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String issuedDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String expiryDate) {
}
