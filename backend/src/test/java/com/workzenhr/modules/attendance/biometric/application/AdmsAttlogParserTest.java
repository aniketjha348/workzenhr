package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/**
 * Official-format fixtures for the ADMS ATTLOG parser (Wave BG). The serial
 * {@code 0316144680030} is the doc-example device; line shapes follow the
 * official PUSH Communication Protocol tab-separated format.
 */
class AdmsAttlogParserTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final String SN = "0316144680030";

    @Test
    void parsesDocExampleCheckInLine() {
        AdmsAttlogParser.Result result = AdmsAttlogParser.parse(
                "DEV001\t2026-12-08 09:15:00\t0\t1\t0\n", SN, KOLKATA);

        assertThat(result.malformed()).isZero();
        assertThat(result.events()).hasSize(1);
        DeviceEventRequest event = result.events().get(0);
        assertThat(event.serialNumber()).isEqualTo(SN);
        assertThat(event.deviceEmployeeCode()).isEqualTo("DEV001");
        assertThat(event.occurredAt()).isEqualTo("2026-12-08T09:15+05:30");
        assertThat(event.eventType()).isEqualTo("CHECK_IN");
        assertThat(event.verificationMethod()).isEqualTo("FINGERPRINT");
        assertThat(event.externalEventId()).isNull();
        assertThat(event.rawPayload()).contains("DEV001\t2026-12-08 09:15:00\t0\t1\t0");
    }

    @Test
    void statusCodeTableMapsInOutAndBreakUnknown() {
        String body = String.join("\n",
                "E1\t2026-12-08 09:00:00\t0\t1\t0",
                "E1\t2026-12-08 18:00:00\t1\t1\t0",
                "E1\t2026-12-08 13:00:00\t2\t4\t0",
                "E1\t2026-12-08 13:30:00\t3\t4\t0",
                "E1\t2026-12-08 19:00:00\t4\t15\t0",
                "E1\t2026-12-08 21:00:00\t5\t15\t0");

        AdmsAttlogParser.Result result = AdmsAttlogParser.parse(body, SN, KOLKATA);

        assertThat(result.malformed()).isZero();
        assertThat(result.events()).extracting(DeviceEventRequest::eventType)
                .containsExactly("CHECK_IN", "CHECK_OUT", "UNKNOWN", "UNKNOWN", "CHECK_IN", "CHECK_OUT");
        assertThat(result.events()).extracting(DeviceEventRequest::verificationMethod)
                .containsExactly("FINGERPRINT", "FINGERPRINT", "CARD", "CARD", "FACE", "FACE");
    }

    @Test
    void verifyCodeTableMapsKnownAndUnknownNeverGuessed() {
        String body = String.join("\n",
                "E1\t2026-12-08 09:00:00\t0\t0\t0",
                "E1\t2026-12-08 09:01:00\t0\t1\t0",
                "E1\t2026-12-08 09:02:00\t0\t4\t0",
                "E1\t2026-12-08 09:03:00\t0\t15\t0",
                "E1\t2026-12-08 09:04:00\t0\t20\t0",
                "E1\t2026-12-08 09:05:00\t0\t25\t0",
                "E1\t2026-12-08 09:06:00\t0\t99\t0");

        AdmsAttlogParser.Result result = AdmsAttlogParser.parse(body, SN, KOLKATA);

        assertThat(result.events()).extracting(DeviceEventRequest::verificationMethod)
                .containsExactly("PIN", "FINGERPRINT", "CARD", "FACE", "FACE_OR_CARD", "UNKNOWN", "UNKNOWN");
        // Raw payload preserves the 25 (palm) code verbatim for audit.
        assertThat(result.events().get(5).rawPayload()).contains("\t25\t");
    }

    @Test
    void malformedLinesAreCountedAndSkippedAndExtraColumnsIgnored() {
        String body = String.join("\n",
                "E1\t2026-12-08 09:00:00\t0\t1\t0\tEXTRA1\tEXTRA2\tMASk\t36.5",
                "broken-line-without-tabs",
                "E2\tnot-a-time\t0\t1\t0",
                "E3\t2026-12-08 09:00:00\tnotanumber\t1\t0",
                "\t2026-12-08 09:00:00\t0\t1\t0",
                "",
                "E4\t2026-12-08T18:45:00.250\t1\t4\t0");

        AdmsAttlogParser.Result result = AdmsAttlogParser.parse(body, SN, KOLKATA);

        assertThat(result.events()).hasSize(2);
        assertThat(result.malformed()).isEqualTo(4);
        assertThat(result.events().get(0).deviceEmployeeCode()).isEqualTo("E1");
        assertThat(result.events().get(1).occurredAt()).isEqualTo("2026-12-08T18:45:00.250+05:30");
        assertThat(result.events().get(1).eventType()).isEqualTo("CHECK_OUT");
    }

    @Test
    void blankBodyParsesToNothing() {
        AdmsAttlogParser.Result result = AdmsAttlogParser.parse("  \n\n", SN, KOLKATA);
        assertThat(result.events()).isEmpty();
        assertThat(result.malformed()).isZero();
        assertThat(result.totalLines()).isZero();
    }
}
