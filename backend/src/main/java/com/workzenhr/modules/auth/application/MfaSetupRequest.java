package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Current-password re-authentication required before creating a pending MFA secret. */
public record MfaSetupRequest(
        @NotBlank @Size(max = 256) String currentPassword
) {
}
