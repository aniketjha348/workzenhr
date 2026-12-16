package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code TenantPatchSchema} ({@code validators/tenant.schema.ts}).
 * All fields optional; explicit nulls on industry/companySize/about/customDomain
 * clear the stored value in TS (the future impl must distinguish absent vs null
 * only if the HTTP layer preserves it — see docs risks).
 */
public record UpdateTenantRequestDto(
        @Size(min = 2, max = 100) String name,
        @Size(min = 2, max = 80) String ownerName,
        @Email @Size(max = 120) String ownerEmail,
        @Size(max = 60) String industry,
        @Size(max = 30) String companySize,
        @Size(max = 600) String about,
        @Size(max = 120) String customDomain) {
}
