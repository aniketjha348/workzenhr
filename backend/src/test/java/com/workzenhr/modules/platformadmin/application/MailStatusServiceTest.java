package com.workzenhr.modules.platformadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.platform.tenant.MailDiagnosticsRecorder;
import com.workzenhr.platform.tenant.MailPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MailStatusServiceTest {

    private static final PlatformActorContextDto ACTOR =
            new PlatformActorContextDto("sa-1", "ops@workzenhr.example", "OPERATIONS");

    private MailDiagnosticsRecorder recorder;
    private MailPort mailPort;
    private PlatformAuditLogRepository auditRepository;
    private MailStatusService service;

    @BeforeEach
    void setUp() {
        recorder = new MailDiagnosticsRecorder();
        mailPort = mock(MailPort.class);
        auditRepository = mock(PlatformAuditLogRepository.class);
        service = new MailStatusService(recorder, mailPort, auditRepository);
    }

    @Test
    void statusMapsRecorderSnapshot() {
        recorder.configure("SMTP", true, "noreply@workzenhr.test", "smtp.workzenhr.test", 587);
        recorder.record(new MailPort.MailRequest(null, "user@example.com", "Test",
                        "<p>Hi</p>", "Hi", "MAIL_TEST"),
                MailPort.MailResult.sent());

        MailStatusDto status = service.status();

        assertEquals("SMTP", status.adapter());
        assertTrue(status.enabled());
        assertEquals("noreply@workzenhr.test", status.fromAddress());
        assertEquals("smtp.workzenhr.test", status.smtpHost());
        assertEquals(Integer.valueOf(587), status.smtpPort());
        assertEquals(1, status.recentAttempts().size());
        MailAttemptDto attempt = status.recentAttempts().get(0);
        assertEquals("SENT", attempt.status());
        assertEquals("MAIL_TEST", attempt.category());
        assertEquals("user@example.com", attempt.to());
        assertEquals("Test", attempt.subject());
        assertEquals("accepted by mail transport", attempt.detail());
        assertNotNull(attempt.at());
    }

    @Test
    void statusHonoursUnconfiguredLogOnlySnapshot() {
        MailStatusDto status = service.status();

        assertEquals("LOG_ONLY", status.adapter());
        assertFalse(status.enabled());
        assertNull(status.fromAddress());
        assertTrue(status.recentAttempts().isEmpty());
    }

    @Test
    void sendTestReturnsMailPortResultVerbatimAndAuditsMaskedDetail() {
        when(mailPort.send(any(MailPort.MailRequest.class)))
                .thenReturn(MailPort.MailResult.notConfigured("mail is not configured"));

        MailTestResultDto result = service.sendTest(
                ACTOR, new MailTestEmailRequestDto("user@example.com"), "203.0.113.9");

        assertEquals("NOT_CONFIGURED", result.status());
        assertEquals("mail is not configured", result.detail());

        ArgumentCaptor<MailPort.MailRequest> requestCaptor =
                ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort).send(requestCaptor.capture());
        MailPort.MailRequest request = requestCaptor.getValue();
        assertNull(request.tenantId());
        assertEquals("user@example.com", request.to());
        assertEquals("WorkZen HR mail delivery test", request.subject());
        assertEquals("MAIL_TEST", request.category());
        assertNotNull(request.htmlBody());
        assertNotNull(request.textBody());

        ArgumentCaptor<PlatformAuditLog> logCaptor = ArgumentCaptor.forClass(PlatformAuditLog.class);
        verify(auditRepository).save(logCaptor.capture());
        PlatformAuditLog log = logCaptor.getValue();
        assertEquals("platform.mail_test_email", log.getAction());
        assertEquals("PLATFORM_MAIL", log.getEntityType());
        assertEquals("sa-1", log.getActorId());
        assertEquals("ops@workzenhr.example", log.getActorEmail());
        assertEquals("203.0.113.9", log.getIp());
        assertTrue(log.getMetadata().contains("u***@example.com"));
        assertTrue(log.getMetadata().contains("NOT_CONFIGURED"));
        assertTrue(log.getMetadata().contains("mail is not configured"));
        assertFalse(log.getMetadata().contains("user@example.com"));
        assertFalse(log.getMetadata().toLowerCase().contains("password"));
        assertFalse(log.getSummary().contains("user@example.com"));
        assertTrue(log.getSummary().contains("u***@example.com"));
    }

    @Test
    void sendTestReturnsSentVerbatim() {
        when(mailPort.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());

        MailTestResultDto result = service.sendTest(
                ACTOR, new MailTestEmailRequestDto(" person@example.com "), null);

        assertEquals("SENT", result.status());
        assertEquals("accepted by mail transport", result.detail());
        ArgumentCaptor<MailPort.MailRequest> requestCaptor =
                ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mailPort).send(requestCaptor.capture());
        assertEquals("person@example.com", requestCaptor.getValue().to());
    }

    @Test
    void sendTestRejectsBlankRecipientBeforeSendingOrAuditing() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.sendTest(ACTOR, new MailTestEmailRequestDto("  "), null));

        assertEquals(400, ex.status());
        verifyNoInteractions(mailPort, auditRepository);
    }
}
