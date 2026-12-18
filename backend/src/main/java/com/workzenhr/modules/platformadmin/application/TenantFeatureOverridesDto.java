package com.workzenhr.modules.platformadmin.application;

import java.util.Map;

/** Current per-tenant module feature overrides (SEC-02); empty = none. */
public record TenantFeatureOverridesDto(Map<String, Boolean> features) {
}
