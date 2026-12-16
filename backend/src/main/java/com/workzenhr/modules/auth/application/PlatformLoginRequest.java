package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Platform (operator-console) sign-in body — mirrors TS
 * {@code PlatformLoginSchema} ({@code validators/auth.schema.ts}). Kept as
 * its own type, as in TS, even though the shape matches tenant login.
 *
 * <p>{@code totpCode} is required only when the operator has MFA enrolled
 * (V40); a missing code then answers 401 {@code MFA_REQUIRED} so the console
 * can reveal the code field.
 */
public record PlatformLoginRequest(
        @Email @NotBlank @Size(max = 120) String email,
        @NotBlank @Size(max = 72) String password,
        @Size(max = 10) String totpCode
) {

    /** Pre-MFA construction (existing callers/tests). */
    public PlatformLoginRequest(String email, String password) {
        this(email, password, null);
    }
}
