package com.workzenhr.modules.notifications.application;

import java.util.List;
import java.util.Map;

/** TS preferences GET/PUT returns {@code { prefs: {...defaults, ...stored}, kinds: KINDS }}. */
public record NotificationPreferenceResult(
        Map<String, Boolean> prefs,
        List<String> kinds
) {
}
