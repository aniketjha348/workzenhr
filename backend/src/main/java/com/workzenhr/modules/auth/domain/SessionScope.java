package com.workzenhr.modules.auth.domain;

/**
 * The two authorization domains a browser can be signed into at once:
 * a tenant workspace or the platform console. Mirrors the TS
 * {@code "TENANT" | "PLATFORM"} session {@code userType} and the API-facing
 * lowercase {@code "tenant" | "platform"} values (logout {@code scope},
 * {@code /auth/me} {@code userType}).
 */
public enum SessionScope {
    TENANT,
    PLATFORM;

    /**
     * Maps an API-facing scope value to a domain scope. Unknown or missing
     * values fall back to TENANT, matching the TS logout handler
     * ({@code scope === "platform" ? "PLATFORM" : "TENANT"}).
     */
    public static SessionScope fromApiValue(String value) {
        return "platform".equalsIgnoreCase(value) ? PLATFORM : TENANT;
    }
}
