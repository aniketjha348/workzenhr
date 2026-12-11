package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/v1/auth/verify-email body: the raw token delivered to the user. */
public record VerifyEmailRequest(@NotBlank @Size(max = 512) String token) {
}
