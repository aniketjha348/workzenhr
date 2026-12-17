package com.workzenhr.modules.auth.application;

/** Result of a completed self-service password reset. */
public record ResetPasswordResponse(boolean reset, String message) {
}
