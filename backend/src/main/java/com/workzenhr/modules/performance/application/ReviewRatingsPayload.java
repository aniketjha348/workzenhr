package com.workzenhr.modules.performance.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Ratings JSON payload parsing/mapping, extracted verbatim from
 * {@code PerformanceReviewServiceImpl}. Stateless apart from a shared
 * {@link ObjectMapper} (thread-safe for read/write tree operations here).
 */
final class ReviewRatingsPayload {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ReviewRatingsPayload() {
    }

    /**
     * TS merge: {@code {...parse(stored), ...patch}} — patch entries that
     * are present (non-null here) win; unknown stored keys survive.
     */
    static ObjectNode merge(String storedJson, ReviewRatingsDTO patch) {
        ObjectNode merged = parseTree(storedJson);
        if (patch != null) {
            putIfPresent(merged, "delivery", patch.delivery());
            putIfPresent(merged, "quality", patch.quality());
            putIfPresent(merged, "collaboration", patch.collaboration());
            putIfPresent(merged, "ownership", patch.ownership());
            putIfPresent(merged, "communication", patch.communication());
        }
        return merged;
    }

    static ObjectNode parseTree(String storedJson) {
        if (storedJson == null || storedJson.isBlank()) {
            return MAPPER.createObjectNode();
        }
        try {
            JsonNode parsed = MAPPER.readTree(storedJson);
            if (parsed != null && parsed.isObject()) {
                return (ObjectNode) parsed.deepCopy();
            }
        } catch (Exception ex) {
            // TS parseJsonSafe falls back to {}.
        }
        return MAPPER.createObjectNode();
    }

    static String serialize(ObjectNode ratings) {
        try {
            return MAPPER.writeValueAsString(ratings);
        } catch (Exception ex) {
            return "{}";
        }
    }

    /**
     * Stored ratings JSON → typed DTO. TS returns {@code null} when no
     * JSON is stored, otherwise the parsed object ({} on parse failure →
     * an all-null {@link ReviewRatingsDTO} here). Unknown legacy keys are
     * dropped on read-back (documented in docs/modules/performance.md);
     * they survive in storage through {@link #merge(String, ReviewRatingsDTO)}.
     */
    static ReviewRatingsDTO toRatingsDTO(String storedJson) {
        if (storedJson == null) {
            return null;
        }
        ObjectNode tree = parseTree(storedJson);
        return new ReviewRatingsDTO(
                intOrNull(tree.get("delivery")),
                intOrNull(tree.get("quality")),
                intOrNull(tree.get("collaboration")),
                intOrNull(tree.get("ownership")),
                intOrNull(tree.get("communication")));
    }

    private static void putIfPresent(ObjectNode node, String field, Integer value) {
        if (value != null) {
            node.put(field, value);
        }
    }

    private static Integer intOrNull(JsonNode node) {
        return node != null && node.isNumber() ? node.intValue() : null;
    }
}
