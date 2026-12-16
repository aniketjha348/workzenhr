package com.workzenhr.modules.auth.application;

/**
 * Platform user block of a platform session payload — mirrors
 * {@code PlatformSessionPayload.user} in TS {@code modules/auth/types.ts}.
 */
public record PlatformSessionUser(
        String id,
        String name,
        String email,
        String role,
        boolean mustChangePassword
) {
}
