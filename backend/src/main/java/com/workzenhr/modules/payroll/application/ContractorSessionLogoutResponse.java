package com.workzenhr.modules.payroll.application;

/**
 * Contractor portal-session logout result (Wave U3) — mirrors the auth
 * module's {@code LogoutResponse} shape: logout is idempotent for a
 * known session (revoking an already-revoked session is a no-op success
 * that keeps the original {@code revoked_at}).
 */
public record ContractorSessionLogoutResponse(
        boolean ok) {
}
