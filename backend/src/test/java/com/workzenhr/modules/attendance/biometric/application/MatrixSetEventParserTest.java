package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.DeviceEventRequest;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Official-format fixtures for the Matrix setevent parser (Wave BG), per the
 * COSEC push guide appendix field mapping.
 */
class MatrixSetEventParserTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final String SN = "MX-SER-001";

    private Map<String, String> baseParams() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("device-type", "2");
        params.put("serial-no", SN);
        params.put("seq-no", "12345");
        params.put("evt_id", "101");
        params.put("date-dd", "08");
        params.put("date-mm", "12");
        params.put("date-yyyy", "2026");
        params.put("time-hh", "09");
        params.put("time-mm", "15");
        params.put("time-ss", "00");
        params.put("field-1", "101");
        params.put("field-2", "EMP100");
        params.put("field-3", "32");
        params.put("field-4", "0");
        params.put("field-5", "1");
        return params;
    }

    @Test
    void allowedEventWithEntryBecomesCheckIn() {
        Map<String, String> params = baseParams();
        MatrixSetEventParser.Result result = MatrixSetEventParser.parse(
                params, SN, KOLKATA, "serial-no=" + SN + "&evt_id=101&field-4=0");

        assertThat(result.attendanceEvent()).isTrue();
        assertThat(result.malformed()).isZero();
        DeviceEventRequest event = result.event().orElseThrow();
        assertThat(event.serialNumber()).isEqualTo(SN);
        assertThat(event.deviceEmployeeCode()).isEqualTo("EMP100");
        assertThat(event.occurredAt()).isEqualTo("2026-12-08T09:15+05:30");
        assertThat(event.eventType()).isEqualTo("CHECK_IN");
        assertThat(event.verificationMethod()).isEqualTo("UNKNOWN");
        assertThat(event.externalEventId()).isEqualTo("matrix-12345-2026-12-08T09:15");
        assertThat(event.rawPayload()).startsWith("serial-no=");
    }

    @Test
    void allowedEvent105WithExitBecomesCheckOut() {
        Map<String, String> params = baseParams();
        params.put("evt_id", "105");
        params.put("field-4", "1");
        params.put("time-hh", "18");
        params.put("time-mm", "45");

        MatrixSetEventParser.Result result = MatrixSetEventParser.parse(params, SN, KOLKATA, null);

        DeviceEventRequest event = result.event().orElseThrow();
        assertThat(event.eventType()).isEqualTo("CHECK_OUT");
        assertThat(event.occurredAt()).isEqualTo("2026-12-08T18:45+05:30");
        // Raw query null -> params joined as payload.
        assertThat(event.rawPayload()).contains("evt_id=105");
    }

    @Test
    void unknownEntryExitFieldBecomesUnknownKindButStaysAttendance() {
        Map<String, String> params = baseParams();
        params.put("field-4", "7");

        MatrixSetEventParser.Result result = MatrixSetEventParser.parse(params, SN, KOLKATA, null);

        assertThat(result.attendanceEvent()).isTrue();
        assertThat(result.event().orElseThrow().eventType()).isEqualTo("UNKNOWN");
    }

    @Test
    void deniedAndSystemEventsAreSkippedNotMalformed() {
        for (String denied : new String[] {"151", "154", "157", "158", "162", "453", "457"}) {
            Map<String, String> params = baseParams();
            params.put("evt_id", denied);
            MatrixSetEventParser.Result result = MatrixSetEventParser.parse(params, SN, KOLKATA, null);
            assertThat(result.attendanceEvent()).as("evt " + denied).isFalse();
            assertThat(result.malformed()).as("evt " + denied).isZero();
            assertThat(result.event()).isEmpty();
            assertThat(result.reason()).isEqualTo("NON_ATTENDANCE_EVENT_" + denied);
        }
    }

    @Test
    void malformedAllowedEventsAreCounted() {
        Map<String, String> noUser = baseParams();
        noUser.remove("field-2");
        assertThat(MatrixSetEventParser.parse(noUser, SN, KOLKATA, null).malformed()).isEqualTo(1);

        Map<String, String> noSeq = baseParams();
        noSeq.remove("seq-no");
        assertThat(MatrixSetEventParser.parse(noSeq, SN, KOLKATA, null).reason())
                .isEqualTo("MISSING_OR_BAD_SEQ_NO");

        Map<String, String> badDate = baseParams();
        badDate.put("date-dd", "40");
        assertThat(MatrixSetEventParser.parse(badDate, SN, KOLKATA, null).reason())
                .isEqualTo("BAD_DATE_TIME");

        Map<String, String> badEvt = baseParams();
        badEvt.put("evt_id", "abc");
        assertThat(MatrixSetEventParser.parse(badEvt, SN, KOLKATA, null).malformed()).isEqualTo(1);
    }

    @Test
    void seqRolloverExternalIdStaysUniqueByTimestampSuffix() {
        Map<String, String> morning = baseParams();
        Map<String, String> evening = baseParams();
        evening.put("time-hh", "18");

        String morningId = MatrixSetEventParser.parse(morning, SN, KOLKATA, null)
                .event().orElseThrow().externalEventId();
        String eveningId = MatrixSetEventParser.parse(evening, SN, KOLKATA, null)
                .event().orElseThrow().externalEventId();

        assertThat(morningId).isNotEqualTo(eveningId);
        assertThat(morningId).startsWith("matrix-12345-");
    }
}
