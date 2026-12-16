package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code TenantCreateSchema} ({@code validators/tenant.schema.ts}). */
public record CreateTenantRequestDto(
        @NotBlank @Size(min = 2, max = 100) String name,
        @NotBlank @Size(min = 3, max = 30)
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$",
                message = "Slug must be 3-30 chars: lowercase letters, numbers, hyphens.")
        String slug,
        @NotBlank @Size(min = 2, max = 80) String ownerName,
        @NotBlank @Email @Size(max = 120) String ownerEmail,
        @NotBlank @Size(min = 2, max = 40) String planKey,
        @Size(max = 60) String industry) {
}
