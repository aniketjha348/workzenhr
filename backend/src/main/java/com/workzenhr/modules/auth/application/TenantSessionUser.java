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
        boolean mustChangePassword,
        boolean emailVerified,
        boolean emailVerificationDelivered
) {
    /** Backward-compatible constructor; legacy test fixtures represent verified accounts. */
    public TenantSessionUser(String id, String name, String email, String role,
                             String status, String employeeId, boolean mustChangePassword) {
        this(id, name, email, role, status, employeeId, mustChangePassword, true, true);
    }

    /** Backward-compatible constructor for callers that predate delivery-aware payloads. */
    public TenantSessionUser(String id, String name, String email, String role,
                             String status, String employeeId, boolean mustChangePassword,
                             boolean emailVerified) {
        this(id, name, email, role, status, employeeId, mustChangePassword, emailVerified, true);
    }
}
