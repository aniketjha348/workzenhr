package com.workzenhr.modules.attendance.biometric.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Service;

/**
 * Connector bearer-token minting + hashing (Wave BF). Tokens are
 * {@code bzk_conn_<base64url(32 random bytes)>}; only the SHA-256 hex hash is
 * persisted, so a database leak does not yield usable connector credentials.
 * Verification is a hash lookup, never a plaintext comparison.
 */
@Service
public class ConnectorTokenService {

    public static final String TOKEN_PREFIX = "bzk_conn_";

    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    /** Mints a new plaintext token (shown once to the admin; never stored). */
    public String mintToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 hex of a presented token — the only form ever persisted/compared. */
    public String hashToken(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.trim().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    /** Extracts the bearer token from an Authorization / X-Connector-Token header value. */
    public static String extractBearerToken(String authorizationHeader, String connectorTokenHeader) {
        if (authorizationHeader != null && !authorizationHeader.isBlank()) {
            String value = authorizationHeader.trim();
            if (value.regionMatches(true, 0, "Bearer ", 0, 7)) {
                return value.substring(7).trim();
            }
            return value;
        }
        if (connectorTokenHeader != null && !connectorTokenHeader.isBlank()) {
            return connectorTokenHeader.trim();
        }
        return null;
    }
}
