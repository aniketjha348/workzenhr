package com.workzenhr.modules.auth.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Symmetric encryption at rest for TOTP shared secrets (AES-256-GCM,
 * stored as {@code enc:v1:<base64(nonce(12) || ciphertext+tag)>}), the same
 * envelope convention as the custom-fields module.
 *
 * <p>Configuration: {@code workzenhr.auth.totp-encryption-key}
 * ({@code WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY}), a Base64-encoded 32-byte key.
 * A present-but-malformed key fails fast; empty means the legacy plain
 * storage behaviour (enrolments keep working, values are written plaintext).
 * Plain values without the {@code enc:v1:} prefix always read as-is, so
 * enabling a key needs no migration. A value encrypted under a different or
 * removed key cannot be decrypted: {@link #decrypt(String)} logs a warning
 * (no secret/key material) and returns {@code null}, and every caller fails
 * closed (MFA-required login refuses instead of skipping verification).
 */
final class TotpSecretCipher {

    static final String ENC_PREFIX = "enc:v1:";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Logger log = LoggerFactory.getLogger(TotpSecretCipher.class);

    private final SecretKeySpec key;

    TotpSecretCipher(String base64Key) {
        this.key = parseKey(base64Key);
    }

    /** Legacy plaintext wiring (no encryption). */
    static TotpSecretCipher plain() {
        return new TotpSecretCipher("");
    }

    boolean enabled() {
        return key != null;
    }

    /** Encrypts a secret when a key is configured; otherwise returns it unchanged. */
    String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty() || key == null || plaintext.startsWith(ENC_PREFIX)) {
            return plaintext;
        }
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            SECURE_RANDOM.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[nonce.length + ciphertext.length];
            System.arraycopy(nonce, 0, combined, 0, nonce.length);
            System.arraycopy(ciphertext, 0, combined, nonce.length, ciphertext.length);
            return ENC_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt TOTP secret.", ex);
        }
    }

    /**
     * Decrypts a stored secret. Plain values (legacy rows) pass through
     * unchanged. Encrypted values that cannot be decrypted (missing/wrong key,
     * tampering) return {@code null} so callers fail closed.
     */
    String decrypt(String stored) {
        if (stored == null || stored.isEmpty() || !stored.startsWith(ENC_PREFIX)) {
            return stored;
        }
        if (key == null) {
            log.warn("Stored TOTP secret is encrypted but no TOTP encryption key is configured");
            return null;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(ENC_PREFIX.length()));
            if (combined.length <= NONCE_BYTES) {
                log.warn("Stored TOTP secret is truncated or malformed");
                return null;
            }
            byte[] nonce = Arrays.copyOfRange(combined, 0, NONCE_BYTES);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] plaintext = cipher.doFinal(combined, NONCE_BYTES, combined.length - NONCE_BYTES);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            log.warn("Stored TOTP secret could not be decrypted with the configured key");
            return null;
        }
    }

    private static SecretKeySpec parseKey(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            return null;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "workzenhr.auth.totp-encryption-key must be Base64-encoded 32 bytes", ex);
        }
        if (decoded.length != KEY_BYTES) {
            throw new IllegalStateException(
                    "workzenhr.auth.totp-encryption-key must decode to exactly 32 bytes");
        }
        return new SecretKeySpec(decoded, "AES");
    }
}
