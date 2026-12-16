package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for POST /api/v1/auth/mfa/disable — password re-checked before MFA is cleared. */
public record MfaDisableRequest(
        @NotBlank @Size(max = 72) String password
) {
}
