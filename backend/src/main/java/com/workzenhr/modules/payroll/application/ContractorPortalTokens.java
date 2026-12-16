package com.workzenhr.modules.payroll.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Contractor portal-token minting/hashing (Wave S2; V25 column
 * {@code payroll_contractor.portal_token_hash}) — same semantics as the
 * lifecycle module's {@code PreboardingInviteTokens} (package-private there
 * and in auth's {@code EmailVerificationTokens}, so duplicated here): the
 * raw token (32 secure-random bytes, base64url) is returned to the HR caller
 * exactly once at mint/rotate time (delivered out-of-band; no mail sender is
 * wired in this slice) and only its SHA-256 hex digest is ever persisted.
 * Verification hashes the presented token and compares constant-time.
 *
 * <p><b>Expiry (V30):</b> every mint/rotate stamps
 * {@code portal_token_expires_at = now + PORTAL_TOKEN_TTL_DAYS}. Tokens
 * minted before V30 carry a NULL expiry and never expire (legacy) until
 * rotated. An expired token is indistinguishable from a wrong one to the
 * caller — the service answers the same generic 403 for both.</p>
 *
 * <p><b>Sessions (V32/U3):</b> the same generate/hash primitives mint
 * portal-session tokens (table {@code payroll_contractor_session}) with
 * the shorter {@link #SESSION_TTL_HOURS} lifetime — the session is a
 * convenience wrapper around the long-lived portal token, never a
 * replacement for it (the token self-view keeps working untouched after
 * a session is created).</p>
 */
final class ContractorPortalTokens {

    /** Portal-token lifetime in days — the single source for mint expiry. */
    static final long PORTAL_TOKEN_TTL_DAYS = 90;

    /** Portal-session lifetime in hours (Wave U3/V32) — the single source for session expiry. */
    static final long SESSION_TTL_HOURS = 12;

    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private ContractorPortalTokens() {
    }

    static String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String rawToken) {
        if (rawToken == null) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    /** Expiry instant for a token minted at {@code now} (now + TTL). */
    static OffsetDateTime expiryFrom(OffsetDateTime now) {
        return now.plusDays(PORTAL_TOKEN_TTL_DAYS);
    }

    /** Expiry instant for a session created at {@code now} (now + {@link #SESSION_TTL_HOURS}). */
    static OffsetDateTime sessionExpiryFrom(OffsetDateTime now) {
        return now.plusHours(SESSION_TTL_HOURS);
    }

    /**
     * True when {@code expiresAt} is set and {@code now} is at/after it.
     * NULL expiry (legacy pre-V30 token) never expires.
     */
    static boolean isExpired(OffsetDateTime expiresAt, OffsetDateTime now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }

    static boolean matches(String rawToken, String storedHash) {
        if (rawToken == null || storedHash == null) {
            return false;
        }
        String candidate = hash(rawToken);
        return MessageDigest.isEqual(
                candidate.getBytes(StandardCharsets.UTF_8),
                storedHash.getBytes(StandardCharsets.UTF_8));
    }
}
