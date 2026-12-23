package com.workzenhr.platform.infrastructure.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.tenant.MailDiagnosticsRecorder;
import com.workzenhr.platform.tenant.MailPort;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * Adapter + selection tests for the foundation mail port (Workstream 4):
 * SMTP message construction/failure honesty, log-only NOT_CONFIGURED
 * honesty, and config-based adapter selection. Message bodies are only
 * asserted in-memory here; nothing is ever sent to a real server.
 */
class MailPortAdaptersTest {

    private static MailPort.MailRequest request() {
        return new MailPort.MailRequest("t1", "user@corp.test", "Verify your WorkZenHR email",
                "<p>Hello <b>html-marker</b></p>", "Hello text-marker", MailPort.EMAIL_VERIFICATION);
    }

    private static MimeMessage mimeMessage() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    private static String allContent(MimeMessage message) throws Exception {
        StringBuilder sb = new StringBuilder();
        collect(message.getContent(), sb);
        return sb.toString();
    }

    private static void collect(Object content, StringBuilder sb) throws Exception {
        if (content instanceof jakarta.mail.internet.MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                collect(multipart.getBodyPart(i).getContent(), sb);
            }
        } else {
            sb.append(content).append('\n');
        }
    }

    // -- SMTP adapter -------------------------------------------------------

    @Test
    void smtpAdapterBuildsMessageAndReportsSentOnlyAfterTransportAccepts() throws Exception {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(mimeMessage());
        SmtpMailPortAdapter adapter = new SmtpMailPortAdapter(sender, "noreply@workzenhr.test");

        MailPort.MailResult result = adapter.send(request());

        assertTrue(result.isSent());
        assertEquals(MailPort.MailResult.Status.SENT, result.status());
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertEquals("Verify your WorkZenHR email", sent.getSubject());
        assertEquals("user@corp.test", sent.getAllRecipients()[0].toString());
        assertTrue(sent.getFrom()[0].toString().contains("noreply@workzenhr.test"));
        String content = allContent(sent);
        assertTrue(content.contains("html-marker"), "html body must be carried");
        assertTrue(content.contains("text-marker"), "text body must be carried");
    }

    @Test
    void smtpAdapterTransportFailureIsFailedNeverSent() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(mimeMessage());
        doThrow(new MailSendException("smtp down")).when(sender).send(any(MimeMessage.class));
        SmtpMailPortAdapter adapter = new SmtpMailPortAdapter(sender, "noreply@workzenhr.test");

        MailPort.MailResult result = adapter.send(request());

        assertFalse(result.isSent());
        assertEquals(MailPort.MailResult.Status.FAILED, result.status());
    }

    @Test
    void smtpAdapterWithoutFromIsNotConfiguredNeverSent() {
        JavaMailSender sender = mock(JavaMailSender.class);
        SmtpMailPortAdapter adapter = new SmtpMailPortAdapter(sender, " ");

        MailPort.MailResult result = adapter.send(request());

        assertFalse(result.isSent());
        assertEquals(MailPort.MailResult.Status.NOT_CONFIGURED, result.status());
        verify(sender, never()).send(any(MimeMessage.class));
    }

    @Test
    void smtpAdapterInvalidRequestIsInvalidAndSendsNothing() {
        JavaMailSender sender = mock(JavaMailSender.class);
        SmtpMailPortAdapter adapter = new SmtpMailPortAdapter(sender, "noreply@workzenhr.test");

        MailPort.MailResult result = adapter.send(
                new MailPort.MailRequest("t1", " ", "Subject", "<p>x</p>", null));

        assertEquals(MailPort.MailResult.Status.INVALID, result.status());
        verify(sender, never()).createMimeMessage();
    }

    // -- log-only adapter honesty -------------------------------------------

    @Test
    void logOnlyAdapterAlwaysReportsNotConfiguredNeverSent() {
        MailPort adapter = new LogOnlyMailPortAdapter();

        MailPort.MailResult result = adapter.send(request());

        assertFalse(result.isSent(), "unconfigured mail must never fake a sent success");
        assertEquals(MailPort.MailResult.Status.NOT_CONFIGURED, result.status());
    }

    @Test
    void logOnlyAdapterInvalidRequestIsInvalid() {
        MailPort adapter = new LogOnlyMailPortAdapter();

        MailPort.MailResult result = adapter.send(
                new MailPort.MailRequest("t1", "user@corp.test", "", null, null));

        assertEquals(MailPort.MailResult.Status.INVALID, result.status());
    }

    // -- adapter selection by config -----------------------------------------

    @Test
    void selectionDisabledPicksLogOnlyEvenWithSender() {
        JavaMailSender sender = mock(JavaMailSender.class);

        MailPort port = MailPortConfiguration.selectMailPort(
                false, Optional.of(sender), "noreply@workzenhr.test", null);

        assertTrue(port instanceof LogOnlyMailPortAdapter);
        assertEquals(MailPort.MailResult.Status.NOT_CONFIGURED, port.send(request()).status());
    }

    @Test
    void selectionEnabledWithSenderAndFromPicksSmtp() {
        JavaMailSender sender = mock(JavaMailSender.class);

        MailPort port = MailPortConfiguration.selectMailPort(
                true, Optional.of(sender), "noreply@workzenhr.test", null);

        assertTrue(port instanceof SmtpMailPortAdapter);
    }

    @Test
    void selectionEnabledWithoutSenderOrFromPicksLogOnly() {
        assertTrue(MailPortConfiguration.selectMailPort(
                true, Optional.empty(), "noreply@workzenhr.test", null) instanceof LogOnlyMailPortAdapter);
        assertTrue(MailPortConfiguration.selectMailPort(
                true, Optional.of(mock(JavaMailSender.class)), " ", null) instanceof LogOnlyMailPortAdapter);
    }

    @Test
    void manualSenderBuilderAppliesSmtpConfig() {
        JavaMailSenderImpl sender = MailPortConfiguration.buildJavaMailSender(
                "smtp.corp.test", 587, "mailer@corp.test", "secret-from-env", true, true);

        assertEquals("smtp.corp.test", sender.getHost());
        assertEquals(587, sender.getPort());
        assertEquals("mailer@corp.test", sender.getUsername());
        assertEquals("secret-from-env", sender.getPassword());
        assertEquals("smtp", sender.getProtocol());
        assertEquals("true", sender.getJavaMailProperties().getProperty("mail.smtp.auth"));
        assertEquals("true", sender.getJavaMailProperties().getProperty("mail.smtp.starttls.enable"));
    }

    @Test
    void mimeMessageSanityForHelperTypes() throws MessagingException {
        // Guards the Jakarta Mail types the adapter relies on in this runtime.
        MimeMessage message = mimeMessage();
        message.setSubject("sanity");
        assertEquals("sanity", message.getSubject());
    }

    // -- diagnostics recording -------------------------------------------------

    @Test
    void smtpAdapterRecordsSentAndFailedAttemptsWithoutBody() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenReturn(mimeMessage());
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();
        SmtpMailPortAdapter adapter =
                new SmtpMailPortAdapter(sender, "noreply@workzenhr.test", null, recorder);

        adapter.send(request());

        MailDiagnosticsRecorder.Attempt sent = recorder.snapshot().recentAttempts().get(0);
        assertEquals("SENT", sent.status());
        assertEquals(MailPort.EMAIL_VERIFICATION, sent.category());
        assertEquals("user@corp.test", sent.to());
        assertEquals("Verify your WorkZenHR email", sent.subject());
        assertFalse(sent.detail() == null || sent.detail().isBlank());
        assertFalse(sent.toString().contains("html-marker"));
        assertFalse(sent.toString().contains("text-marker"));

        JavaMailSender failing = mock(JavaMailSender.class);
        when(failing.createMimeMessage()).thenReturn(mimeMessage());
        doThrow(new MailSendException("smtp down")).when(failing).send(any(MimeMessage.class));
        SmtpMailPortAdapter failingAdapter =
                new SmtpMailPortAdapter(failing, "noreply@workzenhr.test", null, recorder);

        failingAdapter.send(request());

        MailDiagnosticsRecorder.Attempt failed = recorder.snapshot().recentAttempts().get(0);
        assertEquals("FAILED", failed.status());
        assertTrue(failed.detail().contains("MailSendException"));
    }

    @Test
    void logOnlyAdapterWithRecorderRecordsNotConfigured() {
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();
        LogOnlyMailPortAdapter adapter = new LogOnlyMailPortAdapter(recorder);

        MailPort.MailResult result = adapter.send(request());

        assertEquals(MailPort.MailResult.Status.NOT_CONFIGURED, result.status());
        MailDiagnosticsRecorder.Attempt attempt = recorder.snapshot().recentAttempts().get(0);
        assertEquals("NOT_CONFIGURED", attempt.status());
        assertEquals(MailPort.EMAIL_VERIFICATION, attempt.category());
        assertTrue(attempt.detail().contains("not configured"));
    }

    @Test
    void selectionOverloadWiresRecorderIntoChosenAdapter() {
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();

        MailPort port = MailPortConfiguration.selectMailPort(
                false, Optional.empty(), null, null, recorder);

        assertTrue(port instanceof LogOnlyMailPortAdapter);
        assertEquals(MailPort.MailResult.Status.NOT_CONFIGURED, port.send(request()).status());
        assertEquals(1, recorder.snapshot().recentAttempts().size());
    }

    @Test
    void mailPortBeanRecordsEffectiveDeploymentConfigWithoutPassword() {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "spring.mail.host", "smtp.boot.test",
                "spring.mail.port", "2525")));
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();
        MailPortConfiguration configuration = new MailPortConfiguration();

        MailPort port = configuration.mailPort(provider, environment, recorder,
                false, "from@workzenhr.test", "WorkZen HR", "", 587, "",
                "super-secret-password", true, true);

        assertTrue(port instanceof LogOnlyMailPortAdapter);
        MailDiagnosticsRecorder.Snapshot snapshot = recorder.snapshot();
        assertEquals("LOG_ONLY", snapshot.adapter());
        assertFalse(snapshot.enabled());
        assertEquals("from@workzenhr.test", snapshot.fromAddress());
        assertEquals("smtp.boot.test", snapshot.smtpHost());
        assertEquals(Integer.valueOf(2525), snapshot.smtpPort());
        assertFalse(Arrays.stream(MailDiagnosticsRecorder.Snapshot.class.getRecordComponents())
                .anyMatch(component -> component.getName().toLowerCase().contains("password")));
        assertFalse(Arrays.stream(MailDiagnosticsRecorder.Attempt.class.getRecordComponents())
                .anyMatch(component -> component.getName().toLowerCase().contains("password")));
    }

    @Test
    void mailPortBeanPrefersExplicitWorkzenhrSmtpValuesOverSpringFallback() {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "spring.mail.host", "smtp.boot.test",
                "spring.mail.port", "2525")));
        MailDiagnosticsRecorder recorder = new MailDiagnosticsRecorder();
        MailPortConfiguration configuration = new MailPortConfiguration();

        configuration.mailPort(provider, environment, recorder,
                false, "from@workzenhr.test", "WorkZen HR", "smtp.workzenhr.test", 465,
                "", "super-secret-password", true, true);

        MailDiagnosticsRecorder.Snapshot snapshot = recorder.snapshot();
        assertEquals("smtp.workzenhr.test", snapshot.smtpHost());
        assertEquals(Integer.valueOf(465), snapshot.smtpPort());
    }
}
