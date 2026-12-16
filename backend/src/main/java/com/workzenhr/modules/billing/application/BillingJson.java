package com.workzenhr.modules.billing.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal dependency-free JSON helpers for the billing TEXT columns
 * ({@code features}, {@code modules}, {@code tiersJson}).
 *
 * <p>Module import boundary forbids a JSON library here, so parsing is
 * hand-rolled (same approach as auth's {@code TenantPermissions}): a strict
 * string-array parser for {@code parsePlanModules} semantics
 * (null/malformed/non-string-array -&gt; uninitialized) and safe variants
 * mirroring TS {@code parseJsonSafe} (malformed -&gt; empty fallback, never
 * throws). Writers emit compact JSON with proper string escaping, matching
 * TS {@code JSON.stringify} output shape for these flat structures.
 */
final class BillingJson {

    private BillingJson() {
        throw new AssertionError("utility class");
    }

    // ------------------------------------------------------------------
    // String arrays (features / modules)
    // ------------------------------------------------------------------

    /** TS {@code parseJsonSafe(value, [])}: malformed input degrades to empty. */
    static List<String> parseStringArraySafe(String value) {
        List<String> strict = parseStringArrayStrict(value);
        return strict != null ? strict : List.of();
    }

    /**
     * Strict JSON string-array parse. Returns {@code null} when the text is
     * null/blank, not an array, contains a non-string element, or is
     * malformed — the exact conditions under which TS
     * {@code parsePlanModules} reports "uninitialized".
     */
    static List<String> parseStringArrayStrict(String value) {
        if (value == null) {
            return null;
        }
        Cursor cursor = new Cursor(value);
        cursor.skipWhitespace();
        if (!cursor.consume('[')) {
            return null;
        }
        List<String> result = new ArrayList<>();
        cursor.skipWhitespace();
        if (cursor.consume(']')) {
            cursor.skipWhitespace();
            return cursor.atEnd() ? result : null;
        }
        while (true) {
            cursor.skipWhitespace();
            String element = cursor.parseString();
            if (element == null) {
                return null;
            }
            result.add(element);
            cursor.skipWhitespace();
            if (cursor.consume(',')) {
                continue;
            }
            if (cursor.consume(']')) {
                break;
            }
            return null;
        }
        cursor.skipWhitespace();
        return cursor.atEnd() ? result : null;
    }

    static String stringArrayToJson(List<String> values) {
        StringBuilder out = new StringBuilder("[");
        boolean first = true;
        if (values != null) {
            for (String value : values) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                appendJsonString(out, value == null ? "" : value);
            }
        }
        return out.append(']').toString();
    }

    // ------------------------------------------------------------------
    // Pricing tiers
    // ------------------------------------------------------------------

    /** TS {@code planConfigOf} tiers read: malformed JSON degrades to {@code []}. */
    static List<PricingTierDTO> parseTiersSafe(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        List<PricingTierDTO> tiers = new ArrayList<>();
        int index = 0;
        int length = value.length();
        while (index < length) {
            int open = value.indexOf('{', index);
            if (open < 0) {
                break;
            }
            int close = value.indexOf('}', open);
            if (close < 0) {
                return List.of();
            }
            PricingTierDTO tier = parseTierObject(value.substring(open + 1, close));
            if (tier == null) {
                return List.of();
            }
            tiers.add(tier);
            index = close + 1;
        }
        return List.copyOf(tiers);
    }

    private static PricingTierDTO parseTierObject(String body) {
        Map<String, String> fields = new LinkedHashMap<>();
        Cursor cursor = new Cursor(body);
        while (true) {
            cursor.skipWhitespace();
            if (cursor.atEnd()) {
                break;
            }
            String key = cursor.parseString();
            if (key == null) {
                return null;
            }
            cursor.skipWhitespace();
            if (!cursor.consume(':')) {
                return null;
            }
            cursor.skipWhitespace();
            int start = cursor.pos;
            while (!cursor.atEnd() && cursor.peek() != ',' ) {
                cursor.pos++;
            }
            String raw = body.substring(start, cursor.pos).trim();
            if (raw.isEmpty()) {
                return null;
            }
            fields.put(key, raw);
            cursor.skipWhitespace();
            if (cursor.consume(',')) {
                continue;
            }
            break;
        }
        try {
            int fromSeats = parseIntField(fields.get("fromSeats"), 0);
            Integer toSeats = "null".equals(fields.get("toSeats")) || fields.get("toSeats") == null
                    ? null
                    : Integer.parseInt(fields.get("toSeats"));
            int perSeat = parseIntField(fields.get("perSeatMonthlyPaise"), 0);
            return new PricingTierDTO(fromSeats, toSeats, perSeat);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseIntField(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        return Integer.parseInt(raw.trim());
    }

    static String tiersToJson(List<PricingTierDTO> tiers) {
        StringBuilder out = new StringBuilder("[");
        boolean first = true;
        if (tiers != null) {
            for (PricingTierDTO tier : tiers) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                out.append("{\"fromSeats\":").append(tier.fromSeats());
                out.append(",\"toSeats\":");
                if (tier.toSeats() == null) {
                    out.append("null");
                } else {
                    out.append(tier.toSeats().intValue());
                }
                out.append(",\"perSeatMonthlyPaise\":").append(tier.perSeatMonthlyPaise());
                out.append('}');
            }
        }
        return out.append(']').toString();
    }

    // ------------------------------------------------------------------
    // String escaping
    // ------------------------------------------------------------------

    static void appendJsonString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (ch < 0x20) {
                        out.append(String.format("\\u%04x", (int) ch));
                    } else {
                        out.append(ch);
                    }
                }
            }
        }
        out.append('"');
    }

    /** Tiny cursor over a JSON text for the flat structures billing stores. */
    private static final class Cursor {
        private final String text;
        private int pos;

        Cursor(String text) {
            this.text = text;
        }

        boolean atEnd() {
            return pos >= text.length();
        }

        char peek() {
            return text.charAt(pos);
        }

        void skipWhitespace() {
            while (pos < text.length()) {
                char ch = text.charAt(pos);
                if (ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        boolean consume(char expected) {
            if (pos < text.length() && text.charAt(pos) == expected) {
                pos++;
                return true;
            }
            return false;
        }

        /** Parse a JSON string literal; {@code null} when malformed/unterminated. */
        String parseString() {
            if (!consume('"')) {
                return null;
            }
            StringBuilder value = new StringBuilder();
            while (pos < text.length()) {
                char ch = text.charAt(pos++);
                if (ch == '"') {
                    return value.toString();
                }
                if (ch == '\\') {
                    if (pos >= text.length()) {
                        return null;
                    }
                    char esc = text.charAt(pos++);
                    switch (esc) {
                        case '"' -> value.append('"');
                        case '\\' -> value.append('\\');
                        case '/' -> value.append('/');
                        case 'b' -> value.append('\b');
                        case 'f' -> value.append('\f');
                        case 'n' -> value.append('\n');
                        case 'r' -> value.append('\r');
                        case 't' -> value.append('\t');
                        case 'u' -> {
                            if (pos + 4 > text.length()) {
                                return null;
                            }
                            try {
                                value.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException e) {
                                return null;
                            }
                            pos += 4;
                        }
                        default -> {
                            return null;
                        }
                    }
                    continue;
                }
                value.append(ch);
            }
            return null;
        }
    }
}
