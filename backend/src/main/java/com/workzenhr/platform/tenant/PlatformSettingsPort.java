package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read contract for the client-safe platform settings (feature flags +
 * maintenance slice). Lives in the tenant foundation so business modules
 * (settings) never import platformadmin types; the DB-backed adapter lives
 * in platformadmin's infrastructure and reuses its settings service.
 *
 * <p>Global (not tenant-scoped) data: platform settings apply to every
 * tenant. Implementations must return only the sanitized pick (features +
 * maintenance) — never credentials. An empty result means "no source
 * wired"; consumers then use their documented fallbacks.
 */
public interface PlatformSettingsPort {

    /** Current sanitized platform settings, or empty when unavailable. */
    Optional<PlatformSettingsData> currentSettings();
}
