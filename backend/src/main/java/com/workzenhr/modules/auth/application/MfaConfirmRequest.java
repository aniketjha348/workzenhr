package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for POST /api/v1/auth/mfa/confirm — the 6-digit authenticator code. */
public record MfaConfirmRequest(
        @NotBlank @Size(max = 16) String code
) {
}
