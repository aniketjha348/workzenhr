package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Self-service password reset request body: only the account email. */
public record ForgotPasswordRequest(
        @Email @NotBlank @Size(max = 120) String email
) {
}
