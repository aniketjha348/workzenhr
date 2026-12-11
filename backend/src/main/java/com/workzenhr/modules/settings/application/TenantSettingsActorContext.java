package com.workzenhr.modules.settings.application;

import java.util.List;

/**
 * Mirrors TS {@code TenantSettingsActorContext}: the session-bound tenant
 * and actor the API layer hands to the service. In TS the context also
 * carried the loaded {@code Tenant} row; the Java service loads the
 * organization by {@code tenantId} instead (see
 * {@code docs/modules/settings.md}).
 */
public record TenantSettingsActorContext(
        String tenantId, String actorEmail, String actorRole, List<String> permissions) {
}
