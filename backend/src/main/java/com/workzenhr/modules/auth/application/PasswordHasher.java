package com.workzenhr.modules.auth.application;

/**
 * Password hashing port. <b>Decision (foundation auth wave, master prompt
 * §9):</b> BCrypt with adaptive strength 12 via
 * {@code BcryptPasswordHasher} (infrastructure). Plaintext passwords and
 * reversible equivalents are never stored.
 *
 * <p>Migration implication: the TS backend stored scrypt {@code salt:hash}
 * values. BCrypt verification against a scrypt string simply fails (no
 * exception), so accounts carrying legacy hashes cannot sign in until an
 * administrator/reset flow re-hashes a new password. Verifying scrypt hashes
 * is intentionally NOT implemented.
 */
public interface PasswordHasher {

    /** Hashes a raw password for storage. Never returns the raw value. */
    String hash(String rawPassword);

    /**
     * Whether {@code rawPassword} matches a previously stored hash.
     * Returns {@code false} (never throws) for null/blank/malformed stored
     * values, including legacy scrypt strings.
     */
    boolean matches(String rawPassword, String encodedPassword);

    /**
     * Spends one verification against a fixed dummy hash so login timing does
     * not reveal whether an account exists (TS {@code verifyPasswordDummy}
     * parity). Always returns {@code false} for real user input.
     */
    boolean verifyAgainstDummy(String rawPassword);
}
