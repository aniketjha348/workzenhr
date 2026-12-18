package com.workzenhr.platform.tenant;

import java.util.Map;

/**
 * Read contract for per-tenant module feature overrides (SEC-02). Lives in the
 * tenant foundation so auth (session payload) and billing (API entitlement)
 * never import the platformadmin module; the DB-backed adapter is in
 * platformadmin infrastructure over the tenant row ({@code feature_overrides},
 * V54).
 *
 * <p>Overrides only <b>narrow</b> what a tenant can use: consumers must AND them
 * with the global platform switches ({@link PlatformSettingsPort}) - a tenant
 * override can never re-enable a module the platform disabled.
 *
 * <p>Keys are module feature-flag names (e.g. {@code attendance}); an empty map
 * means no overrides. Implementations must be tenant-scoped and must not leak
 * another tenant's overrides.
 */
public interface TenantFeatureOverridePort {

    /** Tenant-scoped overrides; empty when none exist or the tenant is unknown. */
    Map<String, Boolean> overrides(String tenantId);
}
