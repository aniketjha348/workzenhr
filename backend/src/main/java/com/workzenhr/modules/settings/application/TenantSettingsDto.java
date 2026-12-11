package com.workzenhr.modules.settings.application;

import java.util.Map;

/**
 * Mirrors TS {@code TenantSettingsDTO}: organization + platform feature
 * flags + maintenance, with statutory present only for
 * {@code settings:manage} holders (null otherwise — the gate lives in the
 * service, as in TS).
 */
public record TenantSettingsDto(
        TenantOrganizationDto organization,
        Map<String, Boolean> features,
        MaintenanceDto maintenance,
        StatutoryProfileDto statutory) {
}
