package com.workzenhr.modules.attendance.biometric.application;

/**
 * Server-derived admin actor for biometric mutations (Wave BF): tenant,
 * email and role always come from the authenticated session
 * ({@code CurrentUserProvider}), never from the request body.
 */
public record BiometricActorContext(String tenantId, String actorEmail, String actorRole) {
}
