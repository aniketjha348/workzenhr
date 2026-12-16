package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/**
 * Official-format fixtures for the Hikvision parser (Wave BH). Shapes follow
 * the official ISAPI AccessControllerEvent notification and AcsEvent search
 * response (major=5 access events; success minors 1/22/38/75/113).
 */
class HikvisionEventParserTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static final String NOTIFICATION_JSON = """
            {"eventType":"AccessControllerEvent","AccessControllerEvent":{
              "majorEventType":5,"subEventType":75,
              "time":"2026-11-16T08:59:12+05:00",
              "employeeNoString":"1001","name":"Aliyev Jasur",
              "cardNo":"","doorNo":1,
              "currentVerifyMode":"face","serialNo":5821,
              "attendanceStatus":"checkIn"}}
            """;

    @Test
    void notificationFaceSuccessWithAttendanceStatus() {
        var result = HikvisionEventParser.parse(NOTIFICATION_JSON, "HIK-SN-1", IST);
        assertThat(result.malformed()).isZero();
        assertThat(result.skipped()).isZero();
        assertThat(result.events()).hasSize(1);
        var event = result.events().get(0);
        assertThat(event.deviceEmployeeCode()).isEqualTo("1001");
        assertThat(event.occurredAt()).isEqualTo("2026-11-16T08:59:12+05:00");
        assertThat(event.eventType()).isEqualTo("CHECK_IN");
        assertThat(event.verificationMethod()).isEqualTo("FACE");
        assertThat(event.externalEventId()).isEqualTo("hik-5821");
        assertThat(event.serialNumber()).isEqualTo("HIK-SN-1");
        assertThat(event.rawPayload()).contains("employeeNoString");
    }

    @Test
    void searchResponseFiltersSuccessMinorsOnly() {
        String body = """
                {"AcsEvent":{"searchID":"poll-1","totalMatches":4,"numOfMatches":4,"InfoList":[
                  {"major":5,"minor":113,"time":"2026-11-16T09:01:00+05:00",
                   "employeeNoString":"1002","currentVerifyMode":"fingerPrint","serialNo":5822},
                  {"major":5,"minor":38,"time":"2026-11-16T09:02:00+05:00",
                   "employeeNoString":"1003","cardNo":"A1B2","currentVerifyMode":"card",
                   "serialNo":5823,"attendanceStatus":"checkOut"},
                  {"major":5,"minor":76,"time":"2026-11-16T09:03:00+05:00",
                   "employeeNoString":"","currentVerifyMode":"face","serialNo":5824},
                  {"major":1,"minor":0,"time":"2026-11-16T09:04:00+05:00","serialNo":5825}
                ]}}
                """;
        var result = HikvisionEventParser.parse(body, "HIK-SN-2", IST);
        assertThat(result.malformed()).isZero();
        assertThat(result.skipped()).isEqualTo(2); // stranger (76) + non-access major (1)
        assertThat(result.events()).hasSize(2);

        var finger = result.events().get(0);
        assertThat(finger.deviceEmployeeCode()).isEqualTo("1002");
        assertThat(finger.verificationMethod()).isEqualTo("FINGERPRINT");
        // No attendanceStatus sent -> UNKNOWN (device punchPolicy decides).
        assertThat(finger.eventType()).isEqualTo("UNKNOWN");
        assertThat(finger.externalEventId()).isEqualTo("hik-5822");

        var card = result.events().get(1);
        assertThat(card.verificationMethod()).isEqualTo("CARD");
        assertThat(card.eventType()).isEqualTo("CHECK_OUT");
    }

    @Test
    void deniedAndDoorMinorsAreSkippedNotPunches() {
        String body = """
                {"AccessControllerEvent":{
                  "majorEventType":5,"subEventType":21,
                  "time":"2026-11-16T09:05:00+05:00",
                  "employeeNoString":"1009","currentVerifyMode":"invalid","serialNo":5826}}
                """;
        var result = HikvisionEventParser.parse(body, "HIK-SN-3", IST);
        assertThat(result.events()).isEmpty();
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.malformed()).isZero();
    }

    @Test
    void comboVerifyModesStayUnknownNeverGuessed() {
        assertThat(HikvisionEventParser.verifyMethod("cardOrFaceOrFp")).isEqualTo("UNKNOWN");
        assertThat(HikvisionEventParser.verifyMethod("faceOrFpOrCardOrPw")).isEqualTo("UNKNOWN");
        assertThat(HikvisionEventParser.verifyMethod("invalid")).isEqualTo("UNKNOWN");
        assertThat(HikvisionEventParser.verifyMethod(null)).isEqualTo("UNKNOWN");
        assertThat(HikvisionEventParser.verifyMethod("face")).isEqualTo("FACE");
        assertThat(HikvisionEventParser.verifyMethod("fingerPrint")).isEqualTo("FINGERPRINT");
        assertThat(HikvisionEventParser.verifyMethod("password")).isEqualTo("PIN");
    }

    @Test
    void xmlNotificationParsesKnownTags() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <AccessControllerEvent>
                  <majorEventType>5</majorEventType>
                  <subEventType>1</subEventType>
                  <time>2026-11-16T09:10:00+05:00</time>
                  <employeeNoString>1007</employeeNoString>
                  <cardNo>CARD-9</cardNo>
                  <currentVerifyMode>card</currentVerifyMode>
                  <serialNo>6001</serialNo>
                </AccessControllerEvent>
                """;
        var result = HikvisionEventParser.parse(xml, "HIK-SN-4", IST);
        assertThat(result.malformed()).isZero();
        assertThat(result.events()).hasSize(1);
        var event = result.events().get(0);
        assertThat(event.deviceEmployeeCode()).isEqualTo("1007");
        assertThat(event.verificationMethod()).isEqualTo("CARD");
        assertThat(event.externalEventId()).isEqualTo("hik-6001");
        assertThat(event.rawPayload()).contains("<employeeNoString>1007</employeeNoString>");
    }

    @Test
    void offsetlessTimeUsesTenantZoneAndMalformedCounted() {
        String offsetless = """
                {"AccessControllerEvent":{
                  "majorEventType":5,"subEventType":75,
                  "time":"2026-11-16T10:00:00",
                  "employeeNoString":"1008","currentVerifyMode":"face","serialNo":6002}}
                """;
        var result = HikvisionEventParser.parse(offsetless, "HIK-SN-5", IST);
        assertThat(result.events()).hasSize(1);
        assertThat(result.events().get(0).occurredAt()).isEqualTo("2026-11-16T10:00+05:30");

        // Missing employee code on a success minor -> malformed, never guessed.
        String noEmployee = """
                {"AccessControllerEvent":{
                  "majorEventType":5,"subEventType":75,
                  "time":"2026-11-16T10:01:00+05:00","serialNo":6003}}
                """;
        var bad = HikvisionEventParser.parse(noEmployee, "HIK-SN-5", IST);
        assertThat(bad.events()).isEmpty();
        assertThat(bad.malformed()).isEqualTo(1);

        // Garbage body -> malformed 1 (controller still ACKs; poison isolation).
        assertThat(HikvisionEventParser.parse("not json at all", "HIK-SN-5", IST).malformed()).isEqualTo(1);
        assertThat(HikvisionEventParser.parse("", "HIK-SN-5", IST).malformed()).isZero();
        assertThat(HikvisionEventParser.parse(null, "HIK-SN-5", IST).events()).isEmpty();
    }

    @Test
    void numericEmployeeNoFallbackWhenStringAbsent() {
        String body = """
                {"AccessControllerEvent":{
                  "majorEventType":5,"subEventType":113,
                  "time":"2026-11-16T10:05:00+05:00",
                  "employeeNo":2048,"currentVerifyMode":"fingerPrint","serialNo":6004}}
                """;
        var result = HikvisionEventParser.parse(body, "HIK-SN-6", IST);
        assertThat(result.events()).hasSize(1);
        assertThat(result.events().get(0).deviceEmployeeCode()).isEqualTo("2048");
    }
}
