package com.workzenhr.modules.platformadmin.application;

import java.util.Map;

/**
 * Body for updating a tenant's module feature overrides (SEC-02). Keys are
 * module feature-flag names (e.g. {@code attendance}); values must be explicit
 * booleans. The map replaces the stored overrides entirely; null/empty clears
 * them. Overrides only narrow the global platform switches.
 */
public record UpdateTenantFeatureOverridesRequestDto(Map<String, Boolean> features) {
}
