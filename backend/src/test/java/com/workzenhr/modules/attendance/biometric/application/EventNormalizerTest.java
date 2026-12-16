package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.attendance.biometric.domain.PunchKind;
import com.workzenhr.modules.attendance.biometric.domain.VerificationMethod;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class EventNormalizerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneOffset.UTC);

    @Test
    void parsesOffsetTimestampAndKnownKinds() {
        EventNormalizer.NormalizedPunch punch = EventNormalizer.normalize(
                "EMP001", "2026-12-08T09:15:00+05:30", "IN", "FINGERPRINT", "evt-1", CLOCK);

        assertThat(punch.isValid()).isTrue();
        assertThat(punch.occurredAt()).isEqualTo(Instant.parse("2026-12-08T03:45:00Z"));
        assertThat(punch.eventType()).isEqualTo(PunchKind.CHECK_IN);
        assertThat(punch.verificationMethod()).isEqualTo(VerificationMethod.FINGERPRINT);
        assertThat(punch.payloadHash()).isNotBlank();
    }

    @Test
    void unknownStringsBecomeUnknownNeverGuessed() {
        EventNormalizer.NormalizedPunch punch = EventNormalizer.normalize(
                "EMP001", "2026-12-08T09:15:00+05:30", "SIDEWAYS", "RETINA_SCAN_9000", null, CLOCK);

        assertThat(punch.isValid()).isTrue();
        assertThat(punch.eventType()).isEqualTo(PunchKind.UNKNOWN);
        assertThat(punch.verificationMethod()).isEqualTo(VerificationMethod.UNKNOWN);
    }

    @Test
    void missingOrOverlongEmployeeCodeIsRejected() {
        assertThat(EventNormalizer.normalize(" ", "2026-12-08T09:15:00+05:30", "IN", "CARD", null, CLOCK)
                .rejectReason()).isEqualTo("MISSING_EMPLOYEE_CODE");
        assertThat(EventNormalizer.normalize("X".repeat(65), "2026-12-08T09:15:00+05:30", "IN", "CARD", null, CLOCK)
                .rejectReason()).isEqualTo("EMPLOYEE_CODE_TOO_LONG");
    }

    @Test
    void invalidTimestampIsRejectedNotThrown() {
        assertThat(EventNormalizer.normalize("EMP001", "not-a-date", "IN", "CARD", null, CLOCK)
                .rejectReason()).isEqualTo("INVALID_TIMESTAMP");
        assertThat(EventNormalizer.normalize("EMP001", null, "IN", "CARD", null, CLOCK)
                .rejectReason()).isEqualTo("INVALID_TIMESTAMP");
    }

    @Test
    void farFutureAndStaleTimestampsAreRejected() {
        assertThat(EventNormalizer.normalize("EMP001", "2027-06-08T09:15:00Z", "IN", "CARD", null, CLOCK)
                .rejectReason()).isEqualTo("FUTURE_TIMESTAMP");
        assertThat(EventNormalizer.normalize("EMP001", "2024-01-01T09:15:00Z", "IN", "CARD", null, CLOCK)
                .rejectReason()).isEqualTo("STALE_TIMESTAMP");
    }

    @Test
    void payloadHashIsStableAndMethodSensitive() {
        Instant at = Instant.parse("2026-12-08T03:45:00Z");
        String a = EventNormalizer.payloadHash("EMP001", at, VerificationMethod.FINGERPRINT);
        String b = EventNormalizer.payloadHash("EMP001", at, VerificationMethod.FINGERPRINT);
        String c = EventNormalizer.payloadHash("EMP001", at, VerificationMethod.CARD);
        String d = EventNormalizer.payloadHash("EMP002", at, VerificationMethod.FINGERPRINT);

        assertThat(a).isEqualTo(b);
        assertThat(a).isNotEqualTo(c);
        assertThat(a).isNotEqualTo(d);
        assertThat(a).hasSize(64);
    }
}
