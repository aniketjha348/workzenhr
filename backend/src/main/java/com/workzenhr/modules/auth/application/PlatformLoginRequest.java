package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Platform (operator-console) sign-in body — mirrors TS
 * {@code PlatformLoginSchema} ({@code validators/auth.schema.ts}). Kept as
 * its own type, as in TS, even though the shape matches tenant login.
 */
public record PlatformLoginRequest(
        @Email @NotBlank @Size(max = 120) String email,
        @NotBlank @Size(max = 72) String password
) {
}
