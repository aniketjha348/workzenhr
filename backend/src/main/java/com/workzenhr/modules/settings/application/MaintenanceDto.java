package com.workzenhr.modules.settings.application;

/**
 * Platform maintenance slice of {@code TenantSettingsDTO.maintenance}
 * ({@code { enabled, message } | null} in TS). Owned by platformadmin's
 * platform settings; duplicated here only as the wire shape until a common
 * contract exists. See {@code docs/modules/settings.md}.
 */
public record MaintenanceDto(boolean enabled, String message) {
}
