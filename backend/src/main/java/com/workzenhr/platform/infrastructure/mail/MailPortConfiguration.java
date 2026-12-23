package com.workzenhr.platform.infrastructure.mail;

import com.workzenhr.platform.tenant.MailDiagnosticsRecorder;
import com.workzenhr.platform.tenant.MailPort;
import java.util.Optional;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * Wires exactly one {@link MailPort} bean for the whole application:
 * <ul>
 *   <li>{@link SmtpMailPortAdapter} — only when {@code workzenhr.mail.enabled}
 *       is true AND a {@link JavaMailSender} is available (Boot auto-configured
 *       from {@code spring.mail.*}, or built below from
 *       {@code workzenhr.mail.smtp.*}) AND a {@code From} address resolves;</li>
 *   <li>{@link LogOnlyMailPortAdapter} — in every other case. It returns
 *       {@code NOT_CONFIGURED} for every send (fail-closed honesty: an
 *       unconfigured deployment never reports a message as sent).</li>
 * </ul>
 *
 * <p>A single factory bean (rather than two conditional bean methods) makes
 * the "exactly one MailPort" invariant structural: consumers such as
 * {@code AuthServiceImpl} can inject {@code MailPort} by type with no
 * ambiguity and no missing-bean failure in deployments without mail. The
 * selection rule lives in {@link #selectMailPort} so it is unit-testable
 * without a Spring context.
 *
 * <p>Secrets (SMTP password) come only from the environment via
 * {@code ${WORKZENHR_MAIL_SMTP_PASSWORD:}} placeholders in application.yml;
 * nothing secret is committed. The {@link MailDiagnosticsRecorder} bean
 * records the effective adapter/config for the platform console, never the
 * password.
 */
@Configuration
public class MailPortConfiguration {

    @Bean
    public MailDiagnosticsRecorder mailDiagnosticsRecorder() {
        return new MailDiagnosticsRecorder();
    }

    @Bean("mailTransport")
    public MailPort mailPort(ObjectProvider<JavaMailSender> mailSenderProvider,
                             Environment environment,
                             MailDiagnosticsRecorder mailDiagnosticsRecorder,
                             @Value("${workzenhr.mail.enabled:false}") boolean enabled,
                             @Value("${workzenhr.mail.from:}") String from,
                             @Value("${workzenhr.mail.from-name:}") String fromName,
                             @Value("${workzenhr.mail.smtp.host:}") String smtpHost,
                             @Value("${workzenhr.mail.smtp.port:587}") int smtpPort,
                             @Value("${workzenhr.mail.smtp.username:}") String smtpUsername,
                             @Value("${workzenhr.mail.smtp.password:}") String smtpPassword,
                             @Value("${workzenhr.mail.smtp.auth:true}") boolean smtpAuth,
                             @Value("${workzenhr.mail.smtp.start-tls:true}") boolean smtpStartTls) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null && enabled && smtpHost != null && !smtpHost.isBlank()) {
            sender = buildJavaMailSender(smtpHost, smtpPort, smtpUsername, smtpPassword,
                    smtpAuth, smtpStartTls);
        }
        String resolvedFrom = firstNonBlank(from,
                environment == null ? null : environment.getProperty("spring.mail.username"),
                smtpUsername);
        MailPort port = selectMailPort(enabled, Optional.ofNullable(sender), resolvedFrom,
                fromName, mailDiagnosticsRecorder);
        if (mailDiagnosticsRecorder != null) {
            String adapter = port instanceof SmtpMailPortAdapter ? "SMTP" : "LOG_ONLY";
            String effectiveHost = firstNonBlank(smtpHost,
                    environment == null ? null : environment.getProperty("spring.mail.host"));
            Integer effectivePort = resolvePort(smtpHost, smtpPort, environment);
            mailDiagnosticsRecorder.configure(adapter, enabled, resolvedFrom,
                    effectiveHost, effectivePort);
        }
        return port;
    }

    /**
     * The application-facing mail port: the transport wrapped in the outbox
     * retry decorator. {@code @Primary} so every unqualified injection keeps
     * getting this one; the retry worker asks for {@code mailTransport}
     * explicitly.
     */
    @Bean
    @Primary
    public MailPort outboxMailPort(
            @Qualifier("mailTransport") MailPort mailTransport,
            MailOutboxStore mailOutboxStore) {
        return new OutboxMailPort(mailTransport, mailOutboxStore);
    }

    /**
     * The adapter-selection rule: SMTP only when enabled AND a sender exists
     * AND a From address resolves; otherwise the honest log-only adapter.
     */
    static MailPort selectMailPort(boolean enabled, Optional<JavaMailSender> sender,
                                   String fromAddress, String fromName) {
        return selectMailPort(enabled, sender, fromAddress, fromName, null);
    }

    /** Selection overload that wires the diagnostics recorder into the chosen adapter. */
    static MailPort selectMailPort(boolean enabled, Optional<JavaMailSender> sender,
                                   String fromAddress, String fromName,
                                   MailDiagnosticsRecorder recorder) {
        if (!enabled || sender.isEmpty() || isBlank(fromAddress)) {
            return new LogOnlyMailPortAdapter(recorder);
        }
        return new SmtpMailPortAdapter(sender.get(), fromAddress, fromName, recorder);
    }

    /** Builds a sender from {@code workzenhr.mail.smtp.*} when Boot did not provide one. */
    static JavaMailSenderImpl buildJavaMailSender(String host, int port, String username,
                                                  String password, boolean auth, boolean startTls) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host.trim());
        sender.setPort(port);
        if (!isBlank(username)) {
            sender.setUsername(username.trim());
        }
        if (!isBlank(password)) {
            sender.setPassword(password);
        }
        sender.setProtocol("smtp");
        Properties props = new Properties();
        props.setProperty("mail.smtp.auth", Boolean.toString(auth));
        props.setProperty("mail.smtp.starttls.enable", Boolean.toString(startTls));
        sender.setJavaMailProperties(props);
        return sender;
    }

    private static Integer resolvePort(String smtpHost, int smtpPort, Environment environment) {
        if (!isBlank(smtpHost) || environment == null) {
            return smtpPort;
        }
        String springPort = environment.getProperty("spring.mail.port");
        if (!isBlank(springPort)) {
            try {
                return Integer.parseInt(springPort.trim());
            } catch (NumberFormatException ignored) {
                // Fall through to the workzenhr default.
            }
        }
        return smtpPort;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value.trim();
            }
        }
        return null;
    }
}
