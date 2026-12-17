package com.workzenhr.modules.auth.application;

import java.util.Map;

/**
 * Stored account preferences of the signed-in tenant user (issue #49).
 * Only allow-listed keys are ever returned; absent key = default.
 */
public record UserPreferencesResponse(Map<String, String> preferences) {
}
