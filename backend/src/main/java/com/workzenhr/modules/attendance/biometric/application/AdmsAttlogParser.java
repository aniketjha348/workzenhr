package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure ADMS ATTLOG body parser (Wave BG), per the official ZKTeco
 * "Attendance PUSH Communication Protocol" (2024-07-12): tab-separated lines
 * {@code Pin \t Time(yyyy-MM-dd HH:mm:ss) \t Status \t Verify \t Workcode...}.
 * Visible-light variants append extra trailing fields — ignored here.
 *
 * <p>Status codes: {@code 0} check-in, {@code 1} check-out, {@code 2}
 * break-out, {@code 3} break-in, {@code 4} overtime-in, {@code 5}
 * overtime-out. Break punches map to {@code UNKNOWN} (direction is left to
 * the device punch policy — see docs). Verify codes observed: {@code 0} PIN,
 * {@code 1} fingerprint, {@code 4} card, {@code 15} face, {@code 20}
 * face-or-card, {@code 25} palm; unknown codes become {@code UNKNOWN}, never
 * guessed (the raw line is preserved verbatim as the raw payload).
 *
 * <p>Malformed lines are counted and skipped — never guessed into a punch.
 * ADMS has no per-record event id, so {@code externalEventId} stays null and
 * dedup relies on the canonical payload hash. Device timestamps are
 * device-local; they are converted with the tenant zone into the ISO-offset
 * string {@code EventNormalizer} requires.
 */
public final class AdmsAttlogParser {

    private static final DateTimeFormatter PRIMARY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_RAW_PAYLOAD_LENGTH = 2000;

    /** Parse outcome: valid canonical events plus malformed-line accounting. */
    public record Result(List<DeviceEventRequest> events, int malformed, int totalLines) {
    }

    private AdmsAttlogParser() {
    }

    public static Result parse(String body, String serialNumber, ZoneId zone) {
        if (body == null || body.isBlank()) {
            return new Result(List.of(), 0, 0);
        }
        List<DeviceEventRequest> events = new ArrayList<>();
        int malformed = 0;
        int total = 0;
        for (String rawLine : body.split("\r\n|\r|\n", -1)) {
            if (rawLine.isBlank()) {
                continue;
            }
            total++;
            DeviceEventRequest parsed = parseLine(rawLine, serialNumber, zone);
            if (parsed == null) {
                malformed++;
            } else {
                events.add(parsed);
            }
        }
        return new Result(List.copyOf(events), malformed, total);
    }

    private static DeviceEventRequest parseLine(String rawLine, String serialNumber, ZoneId zone) {
        // Tab-separated; -1 keeps trailing empties so column positions are stable.
        String[] parts = rawLine.split("\t", -1);
        if (parts.length < 5) {
            return null;
        }
        String code = parts[0].trim();
        if (code.isBlank()) {
            return null;
        }
        LocalDateTime occurred = parseTimestamp(parts[1].trim());
        if (occurred == null) {
            return null;
        }
        Integer status = parseCode(parts[2].trim());
        if (status == null) {
            return null;
        }
        String kind = switch (status) {
            case 0, 4 -> "CHECK_IN";
            case 1, 5 -> "CHECK_OUT";
            default -> "UNKNOWN";
        };
        Integer verify = parseCode(parts[3].trim());
        String method = verifyMethod(verify);
        if (verify == null) {
            // Non-numeric verify column: keep the punch, method unknown, raw preserved.
            method = "UNKNOWN";
        }
        String occurredAt = occurred.atZone(zone).toOffsetDateTime().toString();
        String rawPayload = rawLine.length() <= MAX_RAW_PAYLOAD_LENGTH
                ? rawLine : rawLine.substring(0, MAX_RAW_PAYLOAD_LENGTH);
        return new DeviceEventRequest(
                null, serialNumber, code, occurredAt, kind, method, null, rawPayload);
    }

    private static LocalDateTime parseTimestamp(String value) {
        try {
            return LocalDateTime.parse(value, PRIMARY_FORMAT);
        } catch (DateTimeParseException ex) {
            // Fallback: ISO local date-time (fractional seconds / 'T' separator).
            String normalized = value.contains(" ") && !value.contains("T")
                    ? value.replace(' ', 'T') : value;
            try {
                return LocalDateTime.parse(normalized, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            } catch (DateTimeParseException fallbackFailure) {
                return null;
            }
        }
    }

    private static Integer parseCode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String verifyMethod(Integer verify) {
        if (verify == null) {
            return "UNKNOWN";
        }
        return switch (verify) {
            case 0 -> "PIN";
            case 1 -> "FINGERPRINT";
            case 4 -> "CARD";
            case 15 -> "FACE";
            case 20 -> "FACE_OR_CARD";
            default -> "UNKNOWN";
        };
    }
}
