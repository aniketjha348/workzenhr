package com.workzenhr.modules.platformadmin.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Serialization of the per-tenant feature overrides stored in
 * {@code tenant.feature_overrides} (V54). One JSON object of feature-flag key
 * -> boolean; null entries and blank keys are dropped, malformed stored JSON
 * degrades to "no overrides" (the global platform switches still apply).
 *
 * <p>Writers validate input before calling {@link #write}; the lenient
 * {@link #parse} only protects readers from hand-edited rows.
 */
public final class TenantFeatureOverridesJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TenantFeatureOverridesJson() {
    }

    /** Parsed overrides; empty for null/blank/malformed JSON. Never null. */
    public static Map<String, Boolean> parse(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        Map<String, Boolean> parsed;
        try {
            parsed = MAPPER.readValue(json, new TypeReference<LinkedHashMap<String, Boolean>>() {
            });
        } catch (JsonProcessingException ex) {
            return Map.of();
        }
        if (parsed == null || parsed.isEmpty()) {
            return Map.of();
        }
        Map<String, Boolean> clean = new TreeMap<>();
        parsed.forEach((key, value) -> {
            if (key != null && !key.isBlank() && value != null) {
                clean.put(key.trim(), value);
            }
        });
        return Map.copyOf(clean);
    }

    /** Stored form (sorted keys for a stable diff), or null when there is nothing to store. */
    public static String write(Map<String, Boolean> overrides) {
        if (overrides == null || overrides.isEmpty()) {
            return null;
        }
        Map<String, Boolean> clean = new TreeMap<>();
        overrides.forEach((key, value) -> {
            if (key == null || key.isBlank() || value == null) {
                throw new IllegalArgumentException(
                        "Feature override keys must be non-blank and values non-null.");
            }
            clean.put(key.trim(), value);
        });
        if (clean.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(clean);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize feature overrides.", ex);
        }
    }
}
