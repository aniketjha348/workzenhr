package com.workzenhr.modules.auth.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SecureSessionTokenFactoryTest {

    private final SecureSessionTokenFactory factory = new SecureSessionTokenFactory();

    @Test
    void tokensAre43CharBase64UrlAndUnique() {
        String first = factory.newToken();
        String second = factory.newToken();
        assertEquals(43, first.length());
        assertTrue(first.matches("[A-Za-z0-9_-]+"), "expected Base64Url token, got: " + first);
        assertNotEquals(first, second);
    }

    @Test
    void hashIsStable64HexAndDiffersFromToken() {
        String token = factory.newToken();
        String hash = factory.hashToken(token);
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"), "expected SHA-256 hex, got: " + hash);
        assertEquals(hash, factory.hashToken(token));
        assertNotEquals(token, hash);
        assertNotEquals(factory.hashToken(factory.newToken()), hash);
    }

    @Test
    void timeToLiveIsFixed30Days() {
        assertEquals(Duration.ofDays(30), factory.timeToLive());
    }
}
