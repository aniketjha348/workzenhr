package com.workzenhr.platform.tenant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client-safe platform settings (foundation view) consumed by business
 * modules that need the platform feature flags / maintenance slice without
 * importing the platformadmin-owned DTOs (ArchUnit: foundation contracts
 * live here; adapters live in the owning module).
 *
 * <p>{@code features} is defensively copied (unmodifiable). {@code null}
 * features/maintenance mean "not supplied by this source" and stay
 * {@code null} (consumers fall back to their documented defaults) —
 * distinct from an empty/explicit value. Only the tenant-settings slices
 * (features + maintenance) are exposed; email/credentials/demos are never
 * part of this contract.
 */
public record PlatformSettingsData(
        Map<String, Boolean> features,
        Boolean maintenanceEnabled,
        String maintenanceMessage) {

    public PlatformSettingsData {
        if (features != null) {
            features = Collections.unmodifiableMap(new LinkedHashMap<>(features));
        }
    }
}
