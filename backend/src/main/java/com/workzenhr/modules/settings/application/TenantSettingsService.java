package com.workzenhr.modules.settings.application;

/**
 * Tenant organization settings — port of TS
 * {@code tenant-settings.service.server} ({@code getTenantSettings} /
 * {@code updateTenantSettings}). Permission gates stay with the caller:
 * GET requires any tenant context (statutory only for {@code settings:manage}
 * holders, decided inside the service exactly as in TS); PATCH requires
 * {@code settings:manage} and is blocked in maintenance (enforced by the
 * API layer, as in TS). The {@code features}/{@code maintenance} slices
 * come from platformadmin's platform settings through the foundation
 * {@code PlatformSettingsPort} (Wave X) — settings never imports
 * platformadmin.
 */
public interface TenantSettingsService {

    TenantSettingsDto getTenantSettings(TenantSettingsActorContext context);

    /**
     * Organization profile/branding update plus the independent statutory
     * upsert, then the {@code settings.updated} tenant audit. A
     * statutory-only patch must not rewrite the tenant row (TS falls back to
     * the context row when the patch carries no tenant fields).
     */
    TenantSettingsUpdateDto updateTenantSettings(
            TenantSettingsActorContext context, SettingsPatchRequest request);

    /**
     * Current platform maintenance slice (foundation port when wired;
     * {@code null} when unavailable). The controller blocks tenant
     * settings PATCH while maintenance is enabled (TS parity).
     */
    MaintenanceDto currentMaintenance();
}
