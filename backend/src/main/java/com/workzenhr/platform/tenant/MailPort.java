package com.workzenhr.platform.tenant;

/**
 * Foundation mail-delivery port (Workstream 4) — the contract every module
 * uses to send email without depending on a concrete transport.
 *
 * <p>Lives in {@code platform.tenant} following the existing foundation-port
 * precedent ({@link EmployeeDirectoryPort}, {@link AttendanceLopPort},
 * {@link TenantSeatUsagePort}): business modules may depend on foundation
 * packages but never on each other (ModularArchitectureTest), and
 * {@code platform.tenant} itself depends on no business module. Adapters
 * live in {@code platform.infrastructure.mail} (SMTP via
 * {@code JavaMailSender}, plus a fail-closed log-only adapter used when mail
 * is not configured).
 *
 * <p>Honesty contract: implementations return a {@link MailResult} instead of
 * throwing for delivery problems, and an unconfigured deployment MUST return
 * {@link MailResult.Status#NOT_CONFIGURED} — never {@code SENT}. Callers may
 * rely on {@link MailResult#isSent()} being true only when the transport
 * actually accepted the message.
 */
public interface MailPort {

    /** Category for email-verification token deliveries (auth consumer). */
    String EMAIL_VERIFICATION = "EMAIL_VERIFICATION";

    /** Category for self-service password-reset deliveries (auth consumer). */
    String PASSWORD_RESET = "PASSWORD_RESET";

    /** Category for one-time invitation mail (owner workspace invite, preboarding). */
    String INVITATION = "INVITATION";

    /**
     * One outgoing message. {@code tenantId} is the server-resolved tenant
     * the message belongs to (nullable for platform-wide mail); {@code
     * htmlBody} / {@code textBody} may each be null but at least one must be
     * present for a {@code SENT} outcome. {@code category} is a stable tag
     * for logging/templates (e.g. {@link #EMAIL_VERIFICATION}), never
     * recipient-facing content.
     */
    record MailRequest(String tenantId, String to, String subject,
                       String htmlBody, String textBody, String category) {

        /** Convenience ctor without a category tag. */
        public MailRequest(String tenantId, String to, String subject,
                           String htmlBody, String textBody) {
            this(tenantId, to, subject, htmlBody, textBody, null);
        }
    }

    /** Delivery outcome. Only {@link Status#SENT} means the transport accepted the message. */
    record MailResult(Status status, String detail) {

        public enum Status {
            /** Transport accepted the message for delivery. */
            SENT,
            /** No mail transport is configured; nothing was sent. */
            NOT_CONFIGURED,
            /** Transport was configured but rejected/failed the send. */
            FAILED,
            /** Request itself is incomplete (missing recipient/subject/body). */
            INVALID
        }

        public boolean isSent() {
            return status == Status.SENT;
        }

        public static MailResult sent() {
            return new MailResult(Status.SENT, "accepted by mail transport");
        }

        public static MailResult notConfigured(String detail) {
            return new MailResult(Status.NOT_CONFIGURED, detail);
        }

        public static MailResult failed(String detail) {
            return new MailResult(Status.FAILED, detail);
        }

        public static MailResult invalid(String detail) {
            return new MailResult(Status.INVALID, detail);
        }
    }

    /**
     * Sends one message. Implementations must not throw for ordinary
     * transport/configuration problems — report them in the result instead.
     * Implementations must never log message bodies (they may carry secrets
     * such as verification tokens).
     */
    MailResult send(MailRequest request);

    /** Convenience overload of {@link #send(MailRequest)} without a category. */
    default MailResult send(String tenantId, String to, String subject,
                            String htmlBody, String textBody) {
        return send(new MailRequest(tenantId, to, subject, htmlBody, textBody));
    }
}
