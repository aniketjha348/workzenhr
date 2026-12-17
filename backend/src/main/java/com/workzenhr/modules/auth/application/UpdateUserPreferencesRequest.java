package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * Merge request for {@code PUT /api/v1/auth/preferences} (issue #49).
 * Keys/values are validated against the server allow-list; a null value
 * removes that key.
 */
public record UpdateUserPreferencesRequest(
        @NotNull Map<String, String> preferences
) {
}
