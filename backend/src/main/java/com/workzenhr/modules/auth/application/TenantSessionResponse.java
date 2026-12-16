package com.workzenhr.modules.auth.application;

import java.util.List;

/**
 * Tenant session payload returned by tenant login, signup and
 * {@code GET /auth/me} — mirrors TS {@code TenantSessionPayload} in
 * {@code modules/auth/types.ts} field-for-field, including the literal
 * {@code userType: "tenant"} discriminator the frontend branches on.
 * {@code planModules} lists the module keys the tenant's plan entitles
 * (absent-module keys are hidden in the UI).
 */
public record TenantSessionResponse(
        String userType,
        TenantSessionUser user,
        TenantInfoResponse tenant,
        List<String> permissions,
        List<String> planModules
) {
}
