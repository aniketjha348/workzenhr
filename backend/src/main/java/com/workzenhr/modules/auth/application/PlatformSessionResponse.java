package com.workzenhr.modules.auth.application;

/**
 * Platform session payload returned by platform login and {@code GET /auth/me}
 * — mirrors TS {@code PlatformSessionPayload} in {@code modules/auth/types.ts},
 * including the literal {@code userType: "platform"} discriminator.
 */
public record PlatformSessionResponse(
        String userType,
        PlatformSessionUser user
) {
}
