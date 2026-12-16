package com.workzenhr.modules.auth.application;

/**
 * Platform maintenance-mode block carried on the tenant session info —
 * mirrors {@code maintenance} in TS {@code TenantInfo}
 * ({@code { enabled, message } | null}). Sourced from platform settings
 * (platform-admin module); {@code null} on the payload means no block set.
 */
public record MaintenanceInfo(
        boolean enabled,
        String message
) {
}
