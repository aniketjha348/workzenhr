package com.workzenhr.modules.platformadmin.application;

import java.util.Map;

/**
 * Port of {@code PlatformSettings} ({@code platform-settings.server.ts}) as
 * sanitized for the console by {@code platform-settings.service.server.ts}:
 * only the known client-safe keys are ever returned.
 *
 * <p>Mail delivery is configured only through deployment environment
 * variables and surfaced read-only by {@code /api/v1/platform/mail/status};
 * notification-style toggles have no backend consumers, so neither is part
 * of this payload.
 */
public record PlatformSettingsDto(
        String platformName,
        String supportEmail,
        String baseDomain,
        Map<String, Boolean> features,
        MaintenanceSettingsDto maintenance,
        DemoRetentionSettingsDto demoRetention) {

    public record MaintenanceSettingsDto(
            Boolean enabled,
            String message) {
    }

    public record DemoRetentionSettingsDto(
            Boolean enabled,
            Integer retentionDays,
            String mode) {
    }
}
