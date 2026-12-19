package com.workzenhr.modules.performance.application;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON (de)serialisation shared by the issue #113 cycle engine. Columns that
 * hold structured data (template questions, PIP objectives/check-ins, 360
 * ratings) are TEXT, mirroring the existing ratings payload convention.
 * Parse failures degrade to empty structures, never exceptions.
 */
final class PerformanceJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PerformanceJson() {
    }

    static String write(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    static <T> List<T> readList(String json, Class<T> elementType) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JavaType type = MAPPER.getTypeFactory().constructCollectionType(List.class, elementType);
            List<T> parsed = MAPPER.readValue(json, type);
            return parsed == null ? List.of() : parsed;
        } catch (Exception ex) {
            return List.of();
        }
    }

    static Map<String, Integer> readIntMap(String json) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (json == null || json.isBlank()) {
            return out;
        }
        try {
            JsonNode node = MAPPER.readTree(json);
            if (node != null && node.isObject()) {
                node.fields().forEachRemaining(entry -> {
                    if (entry.getValue() != null && entry.getValue().isNumber()) {
                        out.put(entry.getKey(), entry.getValue().intValue());
                    }
                });
            }
        } catch (Exception ex) {
            return new LinkedHashMap<>();
        }
        return out;
    }

    static String writeIntMap(Map<String, Integer> values) {
        ObjectNode node = MAPPER.createObjectNode();
        if (values != null) {
            values.forEach((key, value) -> {
                if (key != null && value != null) {
                    node.put(key, value);
                }
            });
        }
        return node.toString();
    }

    /** Numeric values of a JSON object, e.g. one 360 response's ratings. */
    static List<Integer> numericValues(String json) {
        List<Integer> out = new ArrayList<>();
        for (Integer value : readIntMap(json).values()) {
            if (value != null) {
                out.add(value);
            }
        }
        return out;
    }
}
