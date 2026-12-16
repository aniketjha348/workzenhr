package com.workzenhr.modules.platformadmin.application;

/**
 * Platform settings operations — interface only (no impl in this port wave).
 * Port of {@code platform-settings.service.server.ts} over the settings cache
 * in {@code platform-settings.server.ts} (15s TTL, JSON rows merged over
 * defaults, sanitized client pick). Updates write a PlatformAuditLog row.
 */
public interface PlatformSettingsService {

    PlatformSettingsResponseDto getPlatformSettings();

    PlatformSettingsResponseDto updatePlatformSettings(
            PlatformActorContextDto actor, PlatformSettingsPatchDto patch, String ip);
}
