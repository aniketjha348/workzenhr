package com.workzenhr.modules.auth.application;

/**
 * Result of a verification-token issue/confirm (shape unchanged by
 * Workstream 4). {@code token} carries the RAW token on the issue
 * ("resend") response only when mail was NOT sent (not configured or
 * failed), so the caller can deliver it out-of-band; it is null on confirm
 * and null on issue when the token was delivered by email (MailResult
 * {@code SENT}). The operation stays honest, never fakes delivery.
 */
public record EmailVerificationResponse(boolean verified, String email, String token) {
}
