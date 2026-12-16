package com.workzenhr.modules.attendance.biometric.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Hikvision ISAPI event parser (Wave BH), per the official Hikvision
 * ISAPI documentation (Access Control event types + HTTP host notification):
 *
 * <ul>
 *   <li><b>Notification push</b> (device -> configured HTTP listener):
 *       JSON {@code {"eventType":"AccessControllerEvent", ...}} or the XML
 *       variant (parameterFormatType on the httpHost). Fields used:
 *       {@code majorEventType/subEventType} or {@code major/minor},
 *       {@code time} (ISO-8601), {@code employeeNoString},
 *       {@code currentVerifyMode}, {@code serialNo} (per-device monotonic
 *       event sequence), {@code cardNo}, {@code doorNo},
 *       {@code attendanceStatus}.</li>
 *   <li><b>AcsEvent search response</b> (connector polling):
 *       {@code {"AcsEvent":{"InfoList":[{...same fields...}]}}}.</li>
 * </ul>
 *
 * <p>Only successful access events become punches (major 5, success minor
 * codes 1/22/38/75/113). Denied authentications, door events and stranger
 * detections are counted as skipped — ACKed, never stored. Direction comes
 * from the official {@code attendanceStatus} field when the firmware sends
 * it ({@code checkIn}/{@code checkOut}); otherwise {@code UNKNOWN} and the
 * device punch policy decides. Verify mode maps only exact single-mode
 * {@code currentVerifyMode} strings; combinations and unknown values stay
 * {@code UNKNOWN} (never guessed — the raw payload is preserved verbatim).
 *
 * <p>Timestamps: ISO-8601 with offset passes through as-is; offset-less
 * values are local device time and are converted with the tenant zone
 * (same rule as the other vendor parsers).
 */
public final class HikvisionEventParser {

    private static final int MAX_RAW_PAYLOAD_LENGTH = 4000;

    /** Major event type for access control passes (official ISAPI table). */
    private static final int MAJOR_ACCESS_EVENT = 5;

    /**
     * Minor success codes under major 5 (official ISAPI access-control event
     * types): 1 card valid, 22 fingerprint valid, 38 card authentication
     * success, 75 face authentication success, 113 fingerprint authentication
     * success. Everything else (denied, door, stranger) is not a punch.
     */
    private static final Set<Integer> SUCCESS_MINORS = Set.of(1, 22, 38, 75, 113);

    private static final Pattern XML_TAG = Pattern.compile("<([A-Za-z0-9_]+)>([^<]*)</\\1>");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Parse outcome: valid punches + skipped/malformed accounting. */
    public record Result(List<DeviceEventRequest> events, int skipped, int malformed) {
    }

    private HikvisionEventParser() {
    }

    /**
     * Parse a notification (push) body or an AcsEvent search response body.
     * Accepts JSON or XML notifications. Never throws — malformed input is
     * counted, so callers can still ACK (poison-event isolation).
     */
    public static Result parse(String body, String serialNumber, ZoneId zone) {
        if (body == null || body.isBlank()) {
            return new Result(List.of(), 0, 0);
        }
        String trimmed = body.trim();
        try {
            if (trimmed.startsWith("<")) {
                return parseXmlNotification(trimmed, serialNumber, zone);
            }
            JsonNode root = MAPPER.readTree(trimmed);
            JsonNode infoList = root.path("AcsEvent").path("InfoList");
            if (!infoList.isArray()) {
                infoList = root.path("AcsEvent");
                if (infoList.isArray()) {
                    return parseNodeArray(infoList, serialNumber, zone);
                }
                return parseSingle(root, serialNumber, zone);
            }
            return parseNodeArray(infoList, serialNumber, zone);
        } catch (Exception ex) {
            return new Result(List.of(), 0, 1);
        }
    }

    private static Result parseNodeArray(JsonNode array, String serialNumber, ZoneId zone) {
        List<DeviceEventRequest> events = new ArrayList<>();
        int skipped = 0;
        int malformed = 0;
        for (JsonNode node : array) {
            Outcome outcome = convert(node, serialNumber, zone);
            switch (outcome.kind()) {
                case EVENT -> events.add(outcome.event());
                case SKIPPED -> skipped++;
                case MALFORMED -> malformed++;
            }
        }
        return new Result(List.copyOf(events), skipped, malformed);
    }

    private static Result parseSingle(JsonNode root, String serialNumber, ZoneId zone) {
        JsonNode eventNode = root.path("AccessControllerEvent");
        JsonNode target = eventNode.isObject() ? eventNode : root;
        Outcome outcome = convert(target, serialNumber, zone);
        return switch (outcome.kind()) {
            case EVENT -> new Result(List.of(outcome.event()), 0, 0);
            case SKIPPED -> new Result(List.of(), 1, 0);
            case MALFORMED -> new Result(List.of(), 0, 1);
        };
    }

    private enum Kind { EVENT, SKIPPED, MALFORMED }

    private record Outcome(Kind kind, DeviceEventRequest event) {
        static Outcome event(DeviceEventRequest e) { return new Outcome(Kind.EVENT, e); }
        static Outcome skipped() { return new Outcome(Kind.SKIPPED, null); }
        static Outcome malformed() { return new Outcome(Kind.MALFORMED, null); }
    }

    private static Outcome convert(JsonNode node, String serialNumber, ZoneId zone) {
        Integer major = firstInt(node, "majorEventType", "major");
        Integer minor = firstInt(node, "subEventType", "minor");
        if (major == null || minor == null) {
            return Outcome.malformed();
        }
        if (major != MAJOR_ACCESS_EVENT || !SUCCESS_MINORS.contains(minor)) {
            return Outcome.skipped();
        }
        String employeeCode = text(node, "employeeNoString");
        if (employeeCode == null) {
            String numeric = text(node, "employeeNo");
            employeeCode = numeric;
        }
        if (employeeCode == null || employeeCode.isBlank()) {
            return Outcome.malformed();
        }
        String time = text(node, "time");
        String occurredAt = toOffsetString(time, zone);
        if (occurredAt == null) {
            return Outcome.malformed();
        }
        String kind = kindOf(text(node, "attendanceStatus"));
        String method = verifyMethod(text(node, "currentVerifyMode"));
        String externalId = null;
        JsonNode serialNo = node.get("serialNo");
        if (serialNo != null && serialNo.canConvertToLong()) {
            externalId = "hik-" + serialNo.asLong();
        }
        String rawPayload = truncate(node.toString());
        DeviceEventRequest event = new DeviceEventRequest(
                null, serialNumber, employeeCode.trim(), occurredAt, kind, method, externalId, rawPayload);
        return Outcome.event(event);
    }

    // -- XML notification fallback ---------------------------------------------
    // Hikvision devices configured with parameterFormatType=XML POST an XML
    // AccessControllerEvent document. We extract the flat known tags with a
    // regex (no XXE surface: no parser is instantiated) and reuse the same
    // field rules. Nested photos/base64 blobs are ignored.

    private static Result parseXmlNotification(String xml, String serialNumber, ZoneId zone) {
        JsonNodeShim shim = new JsonNodeShim();
        Matcher matcher = XML_TAG.matcher(xml);
        while (matcher.find()) {
            shim.put(matcher.group(1), matcher.group(2).trim());
        }
        Outcome outcome = convertShim(shim, serialNumber, zone, xml);
        return switch (outcome.kind()) {
            case EVENT -> new Result(List.of(outcome.event()), 0, 0);
            case SKIPPED -> new Result(List.of(), 1, 0);
            case MALFORMED -> new Result(List.of(), 0, 1);
        };
    }

    private static Outcome convertShim(JsonNodeShim fields, String serialNumber, ZoneId zone, String rawXml) {
        Integer major = firstIntShim(fields, "majorEventType", "major");
        Integer minor = firstIntShim(fields, "subEventType", "minor");
        if (major == null || minor == null) {
            return Outcome.malformed();
        }
        if (major != MAJOR_ACCESS_EVENT || !SUCCESS_MINORS.contains(minor)) {
            return Outcome.skipped();
        }
        String employeeCode = fields.get("employeeNoString");
        if (employeeCode == null || employeeCode.isBlank()) {
            employeeCode = fields.get("employeeNo");
        }
        if (employeeCode == null || employeeCode.isBlank()) {
            return Outcome.malformed();
        }
        String occurredAt = toOffsetString(fields.get("time"), zone);
        if (occurredAt == null) {
            return Outcome.malformed();
        }
        String kind = kindOf(fields.get("attendanceStatus"));
        String method = verifyMethod(fields.get("currentVerifyMode"));
        String serialNo = fields.get("serialNo");
        String externalId = serialNo == null ? null : "hik-" + serialNo.trim();
        DeviceEventRequest event = new DeviceEventRequest(
                null, serialNumber, employeeCode.trim(), occurredAt, kind, method, externalId,
                truncate(rawXml));
        return Outcome.event(event);
    }

    /** Minimal string-map node so JSON and XML paths share one field rule set conceptually. */
    private static final class JsonNodeShim {
        private final java.util.Map<String, String> values = new java.util.HashMap<>();
        void put(String key, String value) { values.put(key, value); }
        String get(String key) { return values.get(key); }
        String getOrDefault(String key, String fallback) { return values.getOrDefault(key, fallback); }
    }

    // -- helpers ----------------------------------------------------------------

    private static String toOffsetString(String time, ZoneId zone) {
        if (time == null || time.isBlank()) {
            return null;
        }
        String value = time.trim();
        try {
            return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toString();
        } catch (DateTimeParseException ignored) {
            // fall through to local-date-time interpretation
        }
        try {
            LocalDateTime local = LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            return local.atZone(zone).toOffsetDateTime().toString();
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    /** Official attendanceStatus values; absent/unknown -> UNKNOWN (never guessed). */
    static String kindOf(String attendanceStatus) {
        if (attendanceStatus == null) {
            return "UNKNOWN";
        }
        return switch (attendanceStatus.trim()) {
            case "checkIn" -> "CHECK_IN";
            case "checkOut" -> "CHECK_OUT";
            default -> "UNKNOWN";
        };
    }

    static String verifyMethod(String currentVerifyMode) {
        if (currentVerifyMode == null) {
            return "UNKNOWN";
        }
        return switch (currentVerifyMode.trim()) {
            case "face" -> "FACE";
            case "fingerPrint", "fp" -> "FINGERPRINT";
            case "card" -> "CARD";
            case "password", "pin", "pw" -> "PIN";
            default -> "UNKNOWN";
        };
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asText(null);
        return text == null || text.isBlank() ? null : text;
    }

    private static Integer firstInt(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && value.canConvertToInt()) {
                return value.asInt();
            }
        }
        return null;
    }

    private static Integer firstIntShim(JsonNodeShim fields, String... names) {
        for (String name : names) {
            String value = fields.get(name);
            if (value != null && !value.isBlank()) {
                try {
                    return Integer.valueOf(value.trim());
                } catch (NumberFormatException ignored) {
                    // try next alias
                }
            }
        }
        return null;
    }

    private static String truncate(String value) {
        return value.length() <= MAX_RAW_PAYLOAD_LENGTH
                ? value : value.substring(0, MAX_RAW_PAYLOAD_LENGTH);
    }
}
