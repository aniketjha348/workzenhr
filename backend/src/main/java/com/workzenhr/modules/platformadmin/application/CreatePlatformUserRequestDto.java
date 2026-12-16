package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Port of {@code PlatformUserCreateSchema} ({@code validators/platform-user.schema.ts}); role is OPERATIONS | SUPPORT at invite. */
public record CreatePlatformUserRequestDto(
        @NotBlank @Size(min = 2, max = 80) String name,
        @NotBlank @Email @Size(max = 120) String email,
        @NotBlank String role) {
}
