package com.workzenhr.modules.notifications.application;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal {@code { KIND: boolean }} JSON-text handling for
 * {@code NotificationPreference.prefs} (stored as plain TEXT, mirroring the
 * TS {@code prefs String} column).
 * <p>
 * Jackson is deliberately not used here (module keeps its import surface to
 * java/jakarta/spring/common/auth/notifications); the shape is a flat
 * string-to-boolean object written by
 * {@link NotificationServiceImpl#updatePreferences}, so a small scanner is
 * sufficient. Malformed fragments are skipped (TS {@code parseJsonSafe}
 * degrades to allow-all) and never throw.
 */
public final class NotificationPreferenceJson {

    private NotificationPreferenceJson() {
    }

    /** Parses {@code "KEY":true/false} pairs in encounter order; ignores anything else. */
    static Map<String, Boolean> parseStored(String json) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        if (json == null || json.isBlank()) {
            return out;
        }
        int length = json.length();
        int i = 0;
        while (i < length) {
            if (json.charAt(i) != '"') {
                i++;
                continue;
            }
            int keyStart = i + 1;
            int keyEnd = json.indexOf('"', keyStart);
            if (keyEnd < 0) {
                break;
            }
            String key = json.substring(keyStart, keyEnd);
            int j = keyEnd + 1;
            while (j < length && Character.isWhitespace(json.charAt(j))) {
                j++;
            }
            if (j >= length || json.charAt(j) != ':') {
                i = keyEnd + 1;
                continue;
            }
            j++;
            while (j < length && Character.isWhitespace(json.charAt(j))) {
                j++;
            }
            if (json.startsWith("true", j)) {
                out.put(key, Boolean.TRUE);
                i = j + 4;
            } else if (json.startsWith("false", j)) {
                out.put(key, Boolean.FALSE);
                i = j + 5;
            } else {
                i = j + 1;
            }
        }
        return out;
    }

    /** Serializes prefs as {@code {"KIND":true,"KIND":false}} in map order. */
    static String toJson(Map<String, Boolean> prefs) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Boolean> entry : prefs.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escape(entry.getKey())).append("\":").append(entry.getValue());
        }
        return sb.append('}').toString();
    }

    /**
     * Muted check for delivery: whitespace-insensitive contains on the stored
     * JSON text ({@code "KIND":false}). Intentionally minimal per the impl
     * brief — no full JSON parsing on the delivery path.
     */
    public static boolean isMuted(String prefsJson, String kind) {
        if (prefsJson == null || prefsJson.isBlank() || kind == null || kind.isBlank()) {
            return false;
        }
        String compact = prefsJson.replaceAll("\\s+", "");
        return compact.contains("\"" + kind + "\":false");
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
