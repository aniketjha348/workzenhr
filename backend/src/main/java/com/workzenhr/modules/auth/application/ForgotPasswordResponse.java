package com.workzenhr.modules.auth.application;

/**
 * Neutral acknowledgement for {@code POST /api/v1/auth/forgot-password}.
 * Always the same shape/message whether or not an account exists, so the
 * endpoint cannot be used to enumerate accounts.
 */
public record ForgotPasswordResponse(boolean accepted, String message) {
}
