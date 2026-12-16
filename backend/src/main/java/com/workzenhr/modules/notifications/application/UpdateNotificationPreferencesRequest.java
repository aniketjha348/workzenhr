package com.workzenhr.modules.notifications.application;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

/** TS PUT preferences body: {@code { prefs: Record<KIND, boolean> }} (merged over stored prefs). */
public record UpdateNotificationPreferencesRequest(
        @NotNull Map<String, Boolean> prefs
) {
}
