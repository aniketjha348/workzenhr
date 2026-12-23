package com.workzenhr.platform.tenant;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Bounded diagnostics recorder for the foundation {@link MailPort}.
 *
 * <p>Lives in {@code platform.tenant} so both the mail adapters
 * ({@code platform.infrastructure.mail}) and platform-admin read services
 * (business modules) can depend on it without crossing module boundaries.
 * Configured by {@code MailPortConfiguration} with the effective adapter and
 * non-secret connection details. Recent attempts are capped at the newest 20
 * and never include message bodies or credentials (attempts record routing
 * metadata and the result detail only).
 */
public class MailDiagnosticsRecorder {

    private static final int MAX_ATTEMPTS = 20;

    private String adapter = "LOG_ONLY";
    private boolean enabled;
    private String fromAddress;
    private String smtpHost;
    private Integer smtpPort;
    private final Deque<Attempt> recentAttempts = new ArrayDeque<>();

    /** Replaces the effective adapter/config snapshot (no secrets are accepted). */
    public synchronized void configure(String adapter, boolean enabled, String fromAddress,
                                       String smtpHost, Integer smtpPort) {
        this.adapter = adapter == null || adapter.isBlank() ? "LOG_ONLY" : adapter;
        this.enabled = enabled;
        this.fromAddress = blankToNull(fromAddress);
        this.smtpHost = blankToNull(smtpHost);
        this.smtpPort = smtpPort;
    }

    /** Records one send attempt, newest first, keeping at most 20 entries. */
    public synchronized void record(MailPort.MailRequest request, MailPort.MailResult result) {
        String status = result == null || result.status() == null
                ? "FAILED" : result.status().name();
        String detail = result == null ? null : result.detail();
        Attempt attempt = new Attempt(
                Instant.now(),
                status,
                request == null ? null : request.category(),
                request == null ? null : request.to(),
                request == null ? null : request.subject(),
                detail);
        recentAttempts.addFirst(attempt);
        while (recentAttempts.size() > MAX_ATTEMPTS) {
            recentAttempts.removeLast();
        }
    }

    /** Point-in-time copy of the effective config and recent attempts. */
    public synchronized Snapshot snapshot() {
        return new Snapshot(adapter, enabled, fromAddress, smtpHost, smtpPort,
                List.copyOf(new ArrayList<>(recentAttempts)));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Attempt(
            Instant at,
            String status,
            String category,
            String to,
            String subject,
            String detail) {
    }

    public record Snapshot(
            String adapter,
            boolean enabled,
            String fromAddress,
            String smtpHost,
            Integer smtpPort,
            List<Attempt> recentAttempts) {
    }
}
