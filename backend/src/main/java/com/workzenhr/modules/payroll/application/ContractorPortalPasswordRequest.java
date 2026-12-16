package com.workzenhr.modules.payroll.application;

/**
 * HR set/change-request payload for a contractor's portal password
 * (Wave W3/V35; {@code POST /contractors/{id}/portal-password},
 * {@code payroll:process}). The raw {@code password} is BCrypt-hashed
 * via the foundation auth {@code PasswordHasher} before storage
 * ({@code payroll_contractor.portal_password_hash}) — plaintext is
 * never persisted and never echoed back. Password strength is the
 * documented v1 local rule (see {@code ContractorServiceImpl}): at
 * least 8 characters with a letter and a digit.
 */
public record ContractorPortalPasswordRequest(
        String password) {
}
