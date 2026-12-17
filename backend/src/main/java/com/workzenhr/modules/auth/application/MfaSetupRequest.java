package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Current-password proof required before creating or replacing a pending MFA secret. */
public record MfaSetupRequest(
        @NotBlank @Size(max = 72) String password
) {
}
