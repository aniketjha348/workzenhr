package com.workzenhr.modules.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginRateLimiterTest {

    private static final Instant START = Instant.parse("2026-12-09T10:00:00Z");

    @Test
    void allowsUpToTheLimitThenDenies() {
        LoginRateLimiter limiter = new LoginRateLimiter(3, Duration.ofMinutes(15),
                Clock.fixed(START, ZoneOffset.UTC));

        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isFalse();
    }

    @Test
    void keysAreIndependentPerIpHostAndPath() {
        LoginRateLimiter limiter = new LoginRateLimiter(1, Duration.ofMinutes(15),
                Clock.fixed(START, ZoneOffset.UTC));

        assertThat(limiter.tryAcquire("1.1.1.1|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("2.2.2.2|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1|beta|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1|acme|/signup")).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1|acme|/login")).isFalse();
    }

    @Test
    void windowSlidesBackAndAllowsAgain() {
        MutableClock clock = new MutableClock(START);
        LoginRateLimiter limiter = new LoginRateLimiter(2, Duration.ofMinutes(15), clock);

        assertThat(limiter.tryAcquire("k")).isTrue();
        assertThat(limiter.tryAcquire("k")).isTrue();
        assertThat(limiter.tryAcquire("k")).isFalse();

        clock.advance(Duration.ofMinutes(16));
        assertThat(limiter.tryAcquire("k")).isTrue();
    }

    @Test
    void blankKeysAreDeniedAndRetryAfterIsZeroWhenUnlimited() {
        LoginRateLimiter limiter = new LoginRateLimiter(2, Duration.ofMinutes(15),
                Clock.fixed(START, ZoneOffset.UTC));

        assertThat(limiter.tryAcquire(" ")).isFalse();
        assertThat(limiter.retryAfterSeconds("never-seen")).isZero();
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
