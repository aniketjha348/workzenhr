package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;

/**
 * Logout body — mirrors TS {@code LogoutSchema}: {@code scope} is
 * {@code "tenant"} or {@code "platform"} (lowercase, API-facing). Only the
 * named domain's session is revoked; the other domain stays signed in.
 */
public record LogoutRequest(
        @NotBlank String scope
) {
}
