package com.workzenhr.modules.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class TotpServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final long STEP = 30;

    private final TotpService totp = new TotpService();

    @Test
    void verifyStepReturnsTheMatchingCounter() {
        String secret = totp.generateSecret();
        String code = totp.currentCode(secret, NOW);

        assertThat(totp.verifyStep(secret, code, NOW)).isEqualTo(NOW.getEpochSecond() / STEP);
        assertTrue(totp.verify(secret, code, NOW));
    }

    @Test
    void verifyStepAcceptsTheSkewWindowAndReportsItsStep() {
        String secret = totp.generateSecret();
        long current = NOW.getEpochSecond() / STEP;
        String previous = totp.currentCode(secret, Instant.ofEpochSecond((current - 1) * STEP));
        String next = totp.currentCode(secret, Instant.ofEpochSecond((current + 1) * STEP));

        assertThat(totp.verifyStep(secret, previous, NOW)).isEqualTo(current - 1);
        assertThat(totp.verifyStep(secret, next, NOW)).isEqualTo(current + 1);
    }

    @Test
    void verifyStepRejectsMalformedInputsWithMinusOne() {
        String secret = totp.generateSecret();
        assertThat(totp.verifyStep(null, "123456", NOW)).isEqualTo(-1);
        assertThat(totp.verifyStep(secret, null, NOW)).isEqualTo(-1);
        assertThat(totp.verifyStep(secret, "123456", null)).isEqualTo(-1);
        assertThat(totp.verifyStep(secret, "12345", NOW)).isEqualTo(-1);
        assertThat(totp.verifyStep(secret, "12a456", NOW)).isEqualTo(-1);
        assertThat(totp.verifyStep("not base32!", "123456", NOW)).isEqualTo(-1);
    }

    @Test
    void verifyStepRejectsACodeOutsideTheWindow() {
        String secret = totp.generateSecret();
        long current = NOW.getEpochSecond() / STEP;
        String farPast = totp.currentCode(secret, Instant.ofEpochSecond((current - 5) * STEP));

        assertThat(totp.verifyStep(secret, farPast, NOW)).isEqualTo(-1);
        assertFalse(totp.verify(secret, farPast, NOW));
    }

    @Test
    void replayGuardConsumesEachStepOnce() {
        String secret = totp.generateSecret();
        long step = totp.verifyStep(secret, totp.currentCode(secret, NOW), NOW);

        assertFalse(TotpService.isReplay(step, null), "first use is not a replay");
        long nextStep = step + 1;
        assertFalse(TotpService.isReplay(nextStep, step), "a later step is not a replay");
        assertTrue(TotpService.isReplay(step, step), "same step is a replay");
        assertTrue(TotpService.isReplay(step - 1, step), "older step is a replay");
        assertTrue(TotpService.isReplay(-1, null), "unverifiable code is rejected");
    }

    @Test
    void base32RoundTripsArbitraryBytes() {
        byte[] bytes = new byte[20];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i * 11 + 3);
        }
        assertThat(TotpService.base32Decode(TotpService.base32Encode(bytes))).isEqualTo(bytes);
    }

    @Test
    void codesAreSixDigits() {
        String secret = totp.generateSecret();
        assertEquals(6, totp.currentCode(secret, NOW).length());
        assertTrue(totp.currentCode(secret, NOW).chars().allMatch(Character::isDigit));
    }
}
