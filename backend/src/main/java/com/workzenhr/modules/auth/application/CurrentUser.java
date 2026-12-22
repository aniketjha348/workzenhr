package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.SessionScope;
import java.util.List;

/**
 * The authenticated identity resolved from the current session — the value
 * every other module consumes instead of touching request/session internals.
 * Mirrors the TS {@code TenantContext} / {@code PlatformContext} pair in
 * {@code session-context.server.ts}, flattened to primitives.
 *
 * <p>For tenant users: {@code tenantId} is the session-bound workspace id
 * (never taken from the request), {@code employeeId} is the linked employee
 * profile or {@code null} when the login is not employee-linked, and
 * {@code permissions} holds the resolved permission codes ({@code "*"} for
 * owners). For platform users: {@code tenantId} and {@code employeeId} are
 * {@code null} and {@code permissions} is empty.
 *
 * <p>{@code name} is display-only: employee-derived for tenant users
 * (falling back to the email local-part, as in TS session payloads), the
 * stored name for platform users; may be {@code null}.
 *
 * <p>{@code emailVerificationDelivered} records whether a verification mail
 * was ever accepted by the transport: the email-verification gate only
 * applies when it was, so an owner whose mail could not be sent is not
 * locked out of the workspace they just created.
 */
public record CurrentUser(
        String userId,
        String tenantId,
        String email,
        String name,
        String role,
        String status,
        String employeeId,
        boolean mustChangePassword,
        List<String> permissions,
        SessionScope scope,
        boolean emailVerified,
        boolean emailVerificationDelivered
) {
    /** Backward-compatible constructor for callers that predate verification gating. */
    public CurrentUser(String userId, String tenantId, String email, String name, String role,
                       String status, String employeeId, boolean mustChangePassword,
                       List<String> permissions, SessionScope scope) {
        this(userId, tenantId, email, name, role, status, employeeId, mustChangePassword,
                permissions, scope, true);
    }

    /** Backward-compatible constructor for callers that predate delivery-aware gating. */
    public CurrentUser(String userId, String tenantId, String email, String name, String role,
                       String status, String employeeId, boolean mustChangePassword,
                       List<String> permissions, SessionScope scope, boolean emailVerified) {
        this(userId, tenantId, email, name, role, status, employeeId, mustChangePassword,
                permissions, scope, emailVerified, true);
    }
}
