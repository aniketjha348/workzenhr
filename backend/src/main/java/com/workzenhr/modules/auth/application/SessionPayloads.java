package com.workzenhr.modules.auth.application;

import java.util.Map;

/**
 * Shared session-payload construction helpers. Tenant-block fields that need
 * the tenant/billing/platform-settings modules ({@code name}, branding,
 * plan, features, maintenance) are {@code null}/empty in this wave — see
 * docs/modules/auth.md §5 — never fabricated values.
 */
public final class SessionPayloads {

    private SessionPayloads() {
    }

    /** Minimal tenant block bound to the session's server-derived tenant id. */
    public static TenantInfoResponse tenantInfo(String tenantId) {
        return new TenantInfoResponse(
                tenantId, null, null, null, null, null, null, null, null, Map.of(), null);
    }

    /**
     * Display name fallback used until the employees module is reachable:
     * the email local-part (TS payload behaviour when no employee is linked).
     */
    public static String displayName(String email) {
        if (email == null || email.isBlank()) {
            return email;
        }
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }
}
