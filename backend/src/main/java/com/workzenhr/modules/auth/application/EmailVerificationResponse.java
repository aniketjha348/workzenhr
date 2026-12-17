package com.workzenhr.modules.auth.application;

/** Result of issuing or confirming a one-time email-verification token. */
public record EmailVerificationResponse(
        boolean verified,
        String email,
        String token,
        boolean emailSent
) {
    /** Backward-compatible constructor for existing response call sites. */
    public EmailVerificationResponse(boolean verified, String email, String token) {
        this(verified, email, token, false);
    }
}
