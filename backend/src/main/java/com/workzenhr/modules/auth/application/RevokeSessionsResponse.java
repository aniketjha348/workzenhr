package com.workzenhr.modules.auth.application;

/**
 * Result of a session revocation.
 *
 * @param revoked       sessions revoked by this call
 * @param currentRevoked true when the caller's own session was revoked (the
 *                       request identity is cleared; the cookie is now dead)
 */
public record RevokeSessionsResponse(int revoked, boolean currentRevoked) {
}
