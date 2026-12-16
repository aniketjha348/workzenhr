package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Self-service password-change body — mirrors TS {@code ChangePasswordSchema}.
 * The target account is the currently signed-in tenant or platform user, so
 * no user id is accepted here. This is the only endpoint allowed while
 * {@code mustChangePassword} is set.
 */
public record ChangePasswordRequest(
        @NotBlank @Size(max = 72) String currentPassword,
        @NotBlank @Size(min = 8, max = 72) String newPassword
) {
}
