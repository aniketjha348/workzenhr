package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Port of {@code TenantResetAdminSchema} ({@code validators/tenant.schema.ts}). */
public record ResetTenantAdminRequestDto(
        @NotBlank @Size(min = 5, max = 40) String userId) {
}
