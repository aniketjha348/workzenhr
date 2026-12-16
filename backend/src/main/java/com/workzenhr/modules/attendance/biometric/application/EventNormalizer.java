package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.domain.PunchKind;
import com.workzenhr.modules.attendance.biometric.domain.VerificationMethod;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Pure canonical-event normalization (Wave BF): vendor payload fields ->
 * validated canonical punch. No persistence, no business rules beyond shape:
 *
 * <ul>
 *   <li>{@code occurredAt} must be ISO-8601 with offset (device clock drift is
 *       preserved as an {@code Instant}; the tenant-zone conversion happens at
 *       application time via the attendance calculator).</li>
 *   <li>Future events beyond {@code maxFutureSkew} (default 24h) and events
 *       older than {@code maxAge} (default 366d) are rejected — offline queues
 *       older than that surface as FAILED instead of silently back-dating.</li>
 *   <li>Unknown verification/event strings map to {@code UNKNOWN} — never
 *       guessed into a concrete method/kind.</li>
 *   <li>The dedup payload hash is
 *       {@code sha256(deviceEmployeeCode|occurredAtInstant|verificationMethod)}.</li>
 * </ul>
 */
public final class EventNormalizer {

    public static final Duration DEFAULT_MAX_FUTURE_SKEW = Duration.ofHours(24);
    public static final Duration DEFAULT_MAX_AGE = Duration.ofDays(366);

    /** Normalized, validated punch (or the rejection reason). */
    public record NormalizedPunch(
            String deviceEmployeeCode,
            Instant occurredAt,
            PunchKind eventType,
            VerificationMethod verificationMethod,
            String externalEventId,
            String payloadHash,
            String rejectReason) {

        public boolean isValid() {
            return rejectReason == null;
        }
    }

    private EventNormalizer() {
    }

    /**
     * Normalizes one raw vendor event. {@code rawOccurredAt} is accepted at
     * full String precision so malformed values fail here with a reason
     * instead of a Jackson binding error that would poison the whole batch.
     */
    public static NormalizedPunch normalize(
            String deviceEmployeeCode,
            String rawOccurredAt,
            String rawEventType,
            String rawVerificationMethod,
            String externalEventId,
            Clock clock) {
        return normalize(deviceEmployeeCode, rawOccurredAt, rawEventType, rawVerificationMethod,
                externalEventId, clock, DEFAULT_MAX_FUTURE_SKEW, DEFAULT_MAX_AGE);
    }

    public static NormalizedPunch normalize(
            String deviceEmployeeCode,
            String rawOccurredAt,
            String rawEventType,
            String rawVerificationMethod,
            String externalEventId,
            Clock clock,
            Duration maxFutureSkew,
            Duration maxAge) {
        String code = deviceEmployeeCode == null ? "" : deviceEmployeeCode.trim();
        PunchKind kind = toPunchKind(rawEventType);
        VerificationMethod method = toVerificationMethod(rawVerificationMethod);
        String externalId = externalEventId == null || externalEventId.isBlank()
                ? null : externalEventId.trim();

        if (code.isBlank()) {
            return new NormalizedPunch(code, null, kind, method, externalId, null, "MISSING_EMPLOYEE_CODE");
        }
        if (code.length() > 64) {
            return new NormalizedPunch(code, null, kind, method, externalId, null, "EMPLOYEE_CODE_TOO_LONG");
        }

        Instant occurredAt;
        try {
            occurredAt = OffsetDateTime.parse(rawOccurredAt.trim()).toInstant();
        } catch (DateTimeParseException | NullPointerException ex) {
            return new NormalizedPunch(code, null, kind, method, externalId, null, "INVALID_TIMESTAMP");
        }

        Instant now = clock.instant();
        if (occurredAt.isAfter(now.plus(maxFutureSkew))) {
            return new NormalizedPunch(code, occurredAt, kind, method, externalId,
                    payloadHash(code, occurredAt, method), "FUTURE_TIMESTAMP");
        }
        if (occurredAt.isBefore(now.minus(maxAge))) {
            return new NormalizedPunch(code, occurredAt, kind, method, externalId,
                    payloadHash(code, occurredAt, method), "STALE_TIMESTAMP");
        }

        return new NormalizedPunch(code, occurredAt, kind, method, externalId,
                payloadHash(code, occurredAt, method), null);
    }

    /** Stable dedup hash over the canonical identity of a punch. */
    public static String payloadHash(String deviceEmployeeCode, Instant occurredAt, VerificationMethod method) {
        String material = deviceEmployeeCode.trim() + "|" + occurredAt.toString() + "|"
                + (method == null ? VerificationMethod.UNKNOWN.name() : method.name());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static PunchKind toPunchKind(String raw) {
        if (raw == null || raw.isBlank()) {
            return PunchKind.UNKNOWN;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "IN", "CHECK_IN", "CHECKIN", "ENTRY" -> PunchKind.CHECK_IN;
            case "OUT", "CHECK_OUT", "CHECKOUT", "EXIT" -> PunchKind.CHECK_OUT;
            default -> PunchKind.UNKNOWN;
        };
    }

    private static VerificationMethod toVerificationMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return VerificationMethod.UNKNOWN;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "FINGERPRINT", "FP", "FINGER" -> VerificationMethod.FINGERPRINT;
            case "FACE", "FACE_RECOGNITION" -> VerificationMethod.FACE;
            case "CARD", "RFID" -> VerificationMethod.CARD;
            case "PIN", "PASSWORD" -> VerificationMethod.PIN;
            case "FACE_OR_CARD", "FACE_AND_CARD", "MULTI" -> VerificationMethod.FACE_OR_CARD;
            default -> VerificationMethod.UNKNOWN;
        };
    }
}
