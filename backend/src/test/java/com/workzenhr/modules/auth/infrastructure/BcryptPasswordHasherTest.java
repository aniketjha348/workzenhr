package com.workzenhr.modules.auth.infrastructure;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BcryptPasswordHasherTest {

    private final BcryptPasswordHasher hasher = new BcryptPasswordHasher();

    @Test
    void roundtripMatchesAndWrongPasswordFails() {
        String hash = hasher.hash("correct horse battery staple 7");
        assertNotEquals("correct horse battery staple 7", hash);
        assertTrue(hash.startsWith("$2"), "expected a BCrypt hash, got: " + hash);
        assertTrue(hasher.matches("correct horse battery staple 7", hash));
        assertFalse(hasher.matches("wrong password", hash));
    }

    @Test
    void legacyScryptStyleHashNeverMatchesAndDoesNotThrow() {
        // TS storage format salt:hash — must degrade to false, not throw.
        assertFalse(hasher.matches("anything1", "0123456789abcdeffedcba9876543210:deadbeef"));
    }

    @Test
    void nullAndBlankInputsReturnFalse() {
        String hash = hasher.hash("abc12345");
        assertFalse(hasher.matches(null, hash));
        assertFalse(hasher.matches("abc12345", null));
        assertFalse(hasher.matches("abc12345", "  "));
    }

    @Test
    void dummyVerificationAlwaysFalse() {
        assertFalse(hasher.verifyAgainstDummy("whatever1"));
        assertFalse(hasher.verifyAgainstDummy(null));
    }
}
