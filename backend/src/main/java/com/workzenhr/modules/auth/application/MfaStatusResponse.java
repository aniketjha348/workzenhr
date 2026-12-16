package com.workzenhr.modules.auth.application;

/**
 * MFA state for the signed-in tenant user. {@code pending} = a secret is
 * stored but not yet confirmed (enabled=false); login is unaffected until
 * confirmation. Never carries the secret itself.
 */
public record MfaStatusResponse(boolean enabled, boolean pending) {
}
