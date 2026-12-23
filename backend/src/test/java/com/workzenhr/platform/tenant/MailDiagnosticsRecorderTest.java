package com.workzenhr.platform.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Foundation diagnostics recorder for {@link MailPort}: bounded, newest-first
 * attempt list and effective (non-secret) configuration snapshot.
 */
class MailDiagnosticsRecorderTest {

    private static MailPort.MailRequest request(String to, String category) {
        return new MailPort.MailRequest("t-1", to, "Subject for " + to,
                "<p>body</p>", "body", category);
    }

    @Test
    void defaultsAreFailClosedAndEmpty() {
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();

        MailDiagnosticsRecorder.Snapshot snapshot = recorder.snapshot();

        assertEquals("LOG_ONLY", snapshot.adapter());
        assertFalse(snapshot.enabled());
        assertNull(snapshot.fromAddress());
        assertNull(snapshot.smtpHost());
        assertNull(snapshot.smtpPort());
        assertTrue(snapshot.recentAttempts().isEmpty());
    }

    @Test
    void configureStoresEffectiveMailSettings() {
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();

        recorder.configure("SMTP", true, "noreply@workzenhr.test", "smtp.workzenhr.test", 587);

        MailDiagnosticsRecorder.Snapshot snapshot = recorder.snapshot();
        assertEquals("SMTP", snapshot.adapter());
        assertTrue(snapshot.enabled());
        assertEquals("noreply@workzenhr.test", snapshot.fromAddress());
        assertEquals("smtp.workzenhr.test", snapshot.smtpHost());
        assertEquals(Integer.valueOf(587), snapshot.smtpPort());
        assertTrue(snapshot.recentAttempts().isEmpty());
    }

    @Test
    void recordStoresNewestFirstAndKeepsAtMostTwenty() {
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();

        for (int i = 0; i < 25; i++) {
            recorder.record(request("user" + i + "@example.test", "CAT_" + i),
                    i == 24 ? MailPort.MailResult.failed("smtp broke") : MailPort.MailResult.sent());
        }

        List<MailDiagnosticsRecorder.Attempt> attempts = recorder.snapshot().recentAttempts();
        assertEquals(20, attempts.size());
        assertEquals("user24@example.test", attempts.get(0).to());
        assertEquals("FAILED", attempts.get(0).status());
        assertEquals("CAT_24", attempts.get(0).category());
        assertEquals("Subject for user24@example.test", attempts.get(0).subject());
        assertEquals("smtp broke", attempts.get(0).detail());
        assertNotNull(attempts.get(0).at());
        assertEquals("user5@example.test", attempts.get(19).to());
    }

    @Test
    void recordKeepsEachResultStatusVerbatim() {
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();

        recorder.record(request("a@x.test", "MAIL_TEST"), MailPort.MailResult.notConfigured("not configured"));
        recorder.record(request("b@x.test", "MAIL_TEST"), MailPort.MailResult.invalid("bad"));

        List<MailDiagnosticsRecorder.Attempt> attempts = recorder.snapshot().recentAttempts();
        assertEquals(2, attempts.size());
        assertEquals("INVALID", attempts.get(0).status());
        assertEquals("NOT_CONFIGURED", attempts.get(1).status());
        assertEquals("not configured", attempts.get(1).detail());
    }
}
