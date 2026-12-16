package com.workzenhr.modules.notifications.webhook.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class WebhookSignerTest {

    @Test
    void hmacSha256MatchesRfc4231TestCase2() {
        // RFC 4231 Test Case 2: key "Jefe", data "what do ya want for nothing?"
        assertEquals(
                "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
                WebhookSigner.hmacSha256Hex("Jefe", "what do ya want for nothing?"));
    }

    @Test
    void blankSecretMeansUnsigned() {
        assertNull(WebhookSigner.hmacSha256Hex(null, "{}"));
        assertNull(WebhookSigner.hmacSha256Hex("  ", "{}"));
    }

    @Test
    void signingIsDeterministicAndPayloadSensitive() {
        String first = WebhookSigner.hmacSha256Hex("s3cr3t", "{\"a\":1}");
        assertEquals(first, WebhookSigner.hmacSha256Hex("s3cr3t", "{\"a\":1}"));
        org.junit.jupiter.api.Assertions.assertNotEquals(
                first, WebhookSigner.hmacSha256Hex("s3cr3t", "{\"a\":2}"));
        org.junit.jupiter.api.Assertions.assertNotEquals(
                first, WebhookSigner.hmacSha256Hex("other", "{\"a\":1}"));
    }
}
