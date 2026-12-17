package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Issue #20: production must refuse to boot without a TOTP encryption key. */
class TotpEncryptionKeyGuardTest {

    @Test
    void blankKeyFailsStartup() {
        assertThrows(IllegalStateException.class, () -> new TotpEncryptionKeyGuard("").afterPropertiesSet());
        assertThrows(IllegalStateException.class, () -> new TotpEncryptionKeyGuard("  ").afterPropertiesSet());
        assertThrows(IllegalStateException.class, () -> new TotpEncryptionKeyGuard(null).afterPropertiesSet());
    }

    @Test
    void configuredKeyBoots() {
        String key = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        assertDoesNotThrow(() -> new TotpEncryptionKeyGuard(key).afterPropertiesSet());
    }
}
