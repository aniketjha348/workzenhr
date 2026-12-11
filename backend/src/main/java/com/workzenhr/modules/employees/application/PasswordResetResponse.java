package com.workzenhr.modules.employees.application;

/** POST /employees/[id]/reset-password payload: {@code { tempPassword }}. */
public record PasswordResetResponse(String tempPassword) {
}
