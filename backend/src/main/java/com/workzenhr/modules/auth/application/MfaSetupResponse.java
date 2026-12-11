package com.workzenhr.modules.auth.application;

/**
 * One-time enrolment payload: {@code secret} and {@code otpauthUri} are
 * returned exactly once here and never exposed again (status endpoints only
 * report {@code enabled}/{@code pending}). {@code enabled} is false until
 * the user confirms with a code from their authenticator app.
 */
public record MfaSetupResponse(String secret, String otpauthUri, boolean enabled) {
}
