package com.workzenhr.modules.settings.application;

/**
 * PATCH /tenant/settings response: {@code { organization, statutory }}.
 * Unlike the GET payload there are no feature/maintenance slices, and
 * statutory is always present (read back after the upsert).
 */
public record TenantSettingsUpdateDto(
        TenantOrganizationDto organization, StatutoryProfileDto statutory) {
}
