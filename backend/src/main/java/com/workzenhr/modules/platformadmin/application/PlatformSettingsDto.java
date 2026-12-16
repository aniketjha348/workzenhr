package com.workzenhr.modules.platformadmin.application;

import java.util.Map;

/**
 * Port of {@code PlatformSettings} ({@code platform-settings.server.ts}) as
 * sanitized for the console by {@code platform-settings.service.server.ts}:
 * only the known client-safe keys are ever returned.
 */
public record PlatformSettingsDto(
        String platformName,
        String supportEmail,
        String baseDomain,
        EmailSettingsDto email,
        NotificationSettingsDto notifications,
        Map<String, Boolean> features,
        MaintenanceSettingsDto maintenance,
        DemoRetentionSettingsDto demoRetention) {

    public record EmailSettingsDto(
            String driver,
            String from,
            String host,
            Integer port) {
    }

    public record NotificationSettingsDto(
            Boolean leaveEmails,
            Boolean payrollEmails,
            Boolean weeklyDigest) {
    }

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
