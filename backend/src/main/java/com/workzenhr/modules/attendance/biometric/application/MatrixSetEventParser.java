package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

/**
 * Pure Matrix COSEC {@code /setevent} parser (Wave BG), per the official
 * Matrix "COSEC DEVICES PUSH API GUIDE" (v1, July 2019), appendix "User
 * Events": Field-1 = Event ID, Field-2 = User ID, Field-3 = Special Code,
 * Field-4 = Entry/Exit, Field-5 = Door.
 *
 * <p>Only allowed events create attendance punches: {@code 101} (User
 * Allowed) and {@code 105} (User Allowed – Door Not open). Denied
 * ({@code 151+}), system and door events are ACKed and skipped (counted by
 * the caller) — they are access-control facts, not T&amp;A punches. Field-4:
 * {@code 0} = entry (IN), {@code 1} = exit (OUT), anything else UNKNOWN.
 * Field-3 credential bits are NOT decoded this wave (method stays UNKNOWN;
 * the raw query string is preserved).
 *
 * <p>External id {@code matrix-{seq}-{ISO local datetime}}: seq-no rolls over
 * at 500000, so the timestamp suffix prevents false dedup after rollover.
 * Malformed allowed events (blank user id, unparseable date/time, missing
 * seq) are reported as malformed — the controller still ACKs so the device
 * cursor advances (poison-event isolation), but nothing is guessed.
 */
public final class MatrixSetEventParser {

    private static final int MAX_RAW_PAYLOAD_LENGTH = 2000;

    /**
     * Parse outcome. {@code attendanceEvent=false} with {@code malformed=0}
     * means a non-attendance event (denied/system/door) skipped by design.
     */
    public record Result(Optional<DeviceEventRequest> event, boolean attendanceEvent,
                         int malformed, String reason) {
    }

    private MatrixSetEventParser() {
    }

    public static Result parse(Map<String, String> params, String serialNumber,
                                ZoneId zone, String rawQuery) {
        String evtRaw = param(params, "evt_id");
        Integer evtId = parseInt(evtRaw);
        if (evtId == null) {
            return new Result(Optional.empty(), false, 1, "MISSING_OR_BAD_EVT_ID");
        }
        if (evtId != 101 && evtId != 105) {
            return new Result(Optional.empty(), false, 0, "NON_ATTENDANCE_EVENT_" + evtId);
        }

        String userId = param(params, "field-2");
        if (userId == null) {
            return new Result(Optional.empty(), true, 1, "MISSING_USER_ID");
        }
        String seq = param(params, "seq-no");
        if (seq == null || parseInt(seq) == null) {
            return new Result(Optional.empty(), true, 1, "MISSING_OR_BAD_SEQ_NO");
        }
        LocalDateTime occurred = parseDateTime(params);
        if (occurred == null) {
            return new Result(Optional.empty(), true, 1, "BAD_DATE_TIME");
        }

        String field4 = param(params, "field-4");
        String kind = "0".equals(field4) ? "CHECK_IN"
                : "1".equals(field4) ? "CHECK_OUT" : "UNKNOWN";
        String occurredAt = occurred.atZone(zone).toOffsetDateTime().toString();
        String externalId = "matrix-" + seq + "-" + occurred.toString();
        String rawPayload = truncate(rawQuery != null && !rawQuery.isBlank()
                ? rawQuery : joinParams(params));
        DeviceEventRequest event = new DeviceEventRequest(
                null, serialNumber, userId, occurredAt, kind, "UNKNOWN", externalId, rawPayload);
        return new Result(Optional.of(event), true, 0, null);
    }

    private static LocalDateTime parseDateTime(Map<String, String> params) {
        Integer day = parseInt(param(params, "date-dd"));
        Integer month = parseInt(param(params, "date-mm"));
        Integer year = parseInt(param(params, "date-yyyy"));
        Integer hour = parseInt(param(params, "time-hh"));
        Integer minute = parseInt(param(params, "time-mm"));
        Integer second = parseInt(param(params, "time-ss"));
        if (day == null || month == null || year == null || hour == null || minute == null || second == null) {
            return null;
        }
        try {
            return LocalDateTime.of(year, month, day, hour, minute, second);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String joinParams(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue() == null ? "" : entry.getValue());
        }
        return sb.toString();
    }

    private static String param(Map<String, String> params, String key) {
        if (params == null) {
            return null;
        }
        String value = params.get(key);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static Integer parseInt(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String truncate(String value) {
        return value.length() <= MAX_RAW_PAYLOAD_LENGTH
                ? value : value.substring(0, MAX_RAW_PAYLOAD_LENGTH);
    }
}
