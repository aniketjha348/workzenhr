package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import org.junit.jupiter.api.Test;

/** AES-256-GCM envelope for TOTP secrets: legacy passthrough + fail-closed decrypt. */
class TotpSecretCipherTest {

    private static String key(int bytes, int fill) {
        byte[] raw = new byte[bytes];
        java.util.Arrays.fill(raw, (byte) fill);
        return Base64.getEncoder().encodeToString(raw);
    }

    @Test
    void plainCipherLeavesSecretsUntouched() {
        TotpSecretCipher cipher = TotpSecretCipher.plain();

        assertFalse(cipher.enabled());
        assertEquals("JBSWY3DPEHPK3PXP", cipher.encrypt("JBSWY3DPEHPK3PXP"));
        assertEquals("JBSWY3DPEHPK3PXP", cipher.decrypt("JBSWY3DPEHPK3PXP"));
        assertNull(cipher.encrypt(null));
        assertNull(cipher.decrypt(null));
    }

    @Test
    void configuredCipherRoundTripsThroughEncV1Envelope() {
        TotpSecretCipher cipher = new TotpSecretCipher(key(32, 7));
        String secret = "JBSWY3DPEHPK3PXP";

        assertTrue(cipher.enabled());
        String encrypted = cipher.encrypt(secret);

        assertTrue(encrypted.startsWith(TotpSecretCipher.ENC_PREFIX));
        assertFalse(encrypted.contains(secret));
        assertEquals(secret, cipher.decrypt(encrypted));
        // Random nonce: encrypting twice yields different ciphertexts that both decrypt.
        String second = cipher.encrypt(secret);
        assertNotEquals(encrypted, second);
        assertEquals(secret, cipher.decrypt(second));
        // Idempotent: an already-encrypted value is never double-encrypted.
        assertEquals(encrypted, cipher.encrypt(encrypted));
    }

    @Test
    void legacyPlaintextRowsStillReadWhenEncryptionEnabled() {
        TotpSecretCipher cipher = new TotpSecretCipher(key(32, 3));

        assertEquals("JBSWY3DPEHPK3PXP", cipher.decrypt("JBSWY3DPEHPK3PXP"));
    }

    @Test
    void wrongKeyTamperingAndMalformedCiphertextReturnNull() {
        String encrypted = new TotpSecretCipher(key(32, 1)).encrypt("JBSWY3DPEHPK3PXP");

        TotpSecretCipher otherKey = new TotpSecretCipher(key(32, 2));
        assertNull(otherKey.decrypt(encrypted), "wrong key must fail closed");

        TotpSecretCipher cipher = new TotpSecretCipher(key(32, 1));
        String tampered = encrypted.substring(0, encrypted.length() - 2) + "AA";
        assertNull(cipher.decrypt(tampered), "tampered ciphertext must fail closed");
        assertNull(cipher.decrypt(TotpSecretCipher.ENC_PREFIX + "not-base64!!"));
        assertNull(cipher.decrypt(TotpSecretCipher.ENC_PREFIX
                + Base64.getEncoder().encodeToString(new byte[4])));
        // Encrypted value with no key configured at all -> null (caller fails closed).
        assertNull(TotpSecretCipher.plain().decrypt(encrypted));
    }

    @Test
    void malformedKeyFailsFast() {
        assertThrows(IllegalStateException.class, () -> new TotpSecretCipher("not-base64!!"));
        assertThrows(IllegalStateException.class, () -> new TotpSecretCipher(key(16, 1)));
        assertThrows(IllegalStateException.class, () -> new TotpSecretCipher(key(33, 1)));
    }
}
