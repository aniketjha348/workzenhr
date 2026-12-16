package com.workzenhr.modules.auth.application;

/**
 * Tenant user block of a session payload — mirrors {@code TenantSessionPayload.user}
 * in TS {@code modules/auth/types.ts}. {@code name} is the linked employee's
 * full name when present, otherwise the email local-part.
 */
public record TenantSessionUser(
        String id,
        String name,
        String email,
        String role,
        String status,
        String employeeId,
        boolean mustChangePassword
) {
}
