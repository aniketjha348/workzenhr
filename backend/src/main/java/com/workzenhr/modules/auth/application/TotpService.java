package com.workzenhr.modules.auth.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * RFC 4226/6238 TOTP (HMAC-SHA1, 6 digits, 30s step, +/-1 step window).
 * Secrets are stored Base32-encoded; the raw enrollment secret is returned
 * to the caller exactly once at enrollment and never logged.
 */
@Service
public class TotpService {

    private static final char[] BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
    private static final int SECRET_BYTES = 20;
    private static final long STEP_SECONDS = 30;

    private final SecureRandom random = new SecureRandom();

    /** Generates a fresh Base32 secret for enrollment. */
    public String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        return base32Encode(bytes);
    }

    /** Current 6-digit code for a Base32 secret at {@code now}. */
    public String currentCode(String base32Secret, Instant now) {
        byte[] key = base32Decode(base32Secret);
        long counter = (now.getEpochSecond()) / STEP_SECONDS;
        return codeForCounter(key, counter);
    }

    /** Accepts the code for counter-1, counter, counter+1 (clock skew tolerance). */
    public boolean verify(String base32Secret, String code, Instant now) {
        return verifyStep(base32Secret, code, now) >= 0;
    }

    /**
     * Verifies a code and returns the matching RFC 6238 time step (counter),
     * or {@code -1} when the code is malformed or does not match the
     * counter-1/counter/counter+1 window.
     *
     * <p>Callers that need replay protection persist the returned step and
     * reject any later verification whose step is less than or equal to it
     * (RFC 6238 §5.2): a code is single-use even inside its acceptance window.
     */
    public long verifyStep(String base32Secret, String code, Instant now) {
        if (base32Secret == null || code == null || now == null) {
            return -1;
        }
        String normalized = code.trim().replace(" ", "");
        if (normalized.length() != 6 || !normalized.chars().allMatch(Character::isDigit)) {
            return -1;
        }
        final byte[] key;
        try {
            key = base32Decode(base32Secret);
        } catch (IllegalArgumentException ex) {
            return -1;
        }
        long counter = now.getEpochSecond() / STEP_SECONDS;
        byte[] presented = normalized.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (long offset = -1; offset <= 1; offset++) {
            // Constant-time compare: a 6-digit code is low entropy, so the
            // comparison must not leak a prefix-match timing signal.
            byte[] expected = codeForCounter(key, counter + offset)
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            if (expected.length == presented.length
                    && java.security.MessageDigest.isEqual(expected, presented)) {
                return counter + offset;
            }
        }
        return -1;
    }

    /** Replay guard: true when {@code step} was already consumed. */
    public static boolean isReplay(long step, Long lastAcceptedStep) {
        return step < 0 || (lastAcceptedStep != null && step <= lastAcceptedStep);
    }

    private static String codeForCounter(byte[] key, long counter) {
        byte[] message = new byte[8];
        long remaining = counter;
        for (int i = 7; i >= 0; i--) {
            message[i] = (byte) (remaining & 0xff);
            remaining >>= 8;
        }
        final byte[] hash;
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            hash = mac.doFinal(message);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA1 unavailable", ex);
        }
        int offset = hash[hash.length - 1] & 0x0f;
        int binary = ((hash[offset] & 0x7f) << 24)
                | ((hash[offset + 1] & 0xff) << 16)
                | ((hash[offset + 2] & 0xff) << 8)
                | (hash[offset + 3] & 0xff);
        return String.format("%06d", binary % 1_000_000);
    }

    static String base32Encode(byte[] data) {
        StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                out.append(BASE32_ALPHABET[(buffer >> bits) & 0x1f]);
            }
        }
        if (bits > 0) {
            out.append(BASE32_ALPHABET[(buffer << (5 - bits)) & 0x1f]);
        }
        return out.toString();
    }

    static byte[] base32Decode(String encoded) {
        if (encoded == null) {
            throw new IllegalArgumentException("secret is null");
        }
        String normalized = encoded.trim().toUpperCase().replace(" ", "").replace("=", "");
        byte[] out = new byte[normalized.length() * 5 / 8];
        int buffer = 0;
        int bits = 0;
        int index = 0;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            int value;
            if (c >= 'A' && c <= 'Z') {
                value = c - 'A';
            } else if (c >= '2' && c <= '7') {
                value = 26 + (c - '2');
            } else {
                throw new IllegalArgumentException("invalid base32 character: " + c);
            }
            buffer = (buffer << 5) | value;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                out[index++] = (byte) (buffer >> bits);
            }
        }
        return out;
    }
}
