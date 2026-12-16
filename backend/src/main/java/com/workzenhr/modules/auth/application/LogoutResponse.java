package com.workzenhr.modules.auth.application;

/**
 * Logout result — mirrors the TS {@code { ok: true }} body.
 */
public record LogoutResponse(
        boolean ok
) {
}
