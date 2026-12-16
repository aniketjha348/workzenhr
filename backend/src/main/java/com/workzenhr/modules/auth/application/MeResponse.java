package com.workzenhr.modules.auth.application;

/**
 * {@code GET /auth/me} payload — mirrors TS {@code MePayload} in
 * {@code modules/auth/types.ts}. Both authorization domains are carried at
 * once (a browser may hold a tenant and a platform session together);
 * {@code userType} is the primary domain ({@code "tenant"} wins when both
 * exist, else {@code "platform"}, else {@code "none"} with both blocks
 * {@code null}).
 */
public record MeResponse(
        String userType,
        TenantSessionResponse tenant,
        PlatformSessionResponse platform
) {
}
