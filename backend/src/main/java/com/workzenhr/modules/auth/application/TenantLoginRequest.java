package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Tenant sign-in body — mirrors TS {@code TenantLoginSchema}
 * ({@code validators/auth.schema.ts}). The workspace slug is never in the
 * body: in TS it comes from the {@code Host} subdomain
 * ({@code AuthAttemptContext.host()}).
 */
public record TenantLoginRequest(
        @Email @NotBlank @Size(max = 120) String email,
        @NotBlank @Size(max = 72) String password,
        @Size(max = 16) String totpCode
) {
    public TenantLoginRequest(String email, String password) {
        this(email, password, null);
    }
}
