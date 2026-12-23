package com.workzenhr.platform.infrastructure.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Retry schedule: exponential from 5 minutes, capped at 6 hours. */
class MailRetryBackoffTest {

    @Test
    void delaysDoubleThenCapAtSixHours() {
        assertThat(MailRetryBackoff.delayFor(1)).isEqualTo(Duration.ofMinutes(5));
        assertThat(MailRetryBackoff.delayFor(2)).isEqualTo(Duration.ofMinutes(10));
        assertThat(MailRetryBackoff.delayFor(3)).isEqualTo(Duration.ofMinutes(20));
        // Attempt 7 is 5m * 2^6 = 5h20m; attempt 8 hits the 6h cap.
        assertThat(MailRetryBackoff.delayFor(7)).isEqualTo(Duration.ofMinutes(320));
        assertThat(MailRetryBackoff.delayFor(8)).isEqualTo(Duration.ofHours(6));
    }

    @Test
    void invalidAttemptCountsBehaveLikeTheFirstAttempt() {
        assertThat(MailRetryBackoff.delayFor(0)).isEqualTo(Duration.ofMinutes(5));
        assertThat(MailRetryBackoff.delayFor(-3)).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void attemptCapIsEight() {
        assertThat(MailRetryBackoff.MAX_ATTEMPTS).isEqualTo(8);
    }
}
