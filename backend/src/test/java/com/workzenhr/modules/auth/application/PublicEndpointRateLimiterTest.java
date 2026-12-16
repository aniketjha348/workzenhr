package com.workzenhr.modules.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class PublicEndpointRateLimiterTest {

    private static final long START = 1_800_000_000_000L;
    private static final long ONE_HOUR_MS = Duration.ofHours(1).toMillis();

    private static final class FakeClock {
        private final AtomicLong now = new AtomicLong(START);

        long millis() {
            return now.get();
        }

        void advance(Duration duration) {
            now.addAndGet(duration.toMillis());
        }
    }

    private static final String KEY = "203.0.113.7|demo.example.com|POST /api/v1/public/demo-request";

    @Test
    void disabledLimiterAlwaysAllows() {
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(() -> START, false);

        for (int i = 0; i < 100; i++) {
            assertThat(limiter.tryAcquire(KEY, "POST")).isTrue();
        }
        assertThat(limiter.retryAfterSeconds(KEY)).isZero();
    }

    @Test
    void blankOrNullKeyAlwaysAllowsWhenEnabled() {
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(() -> START, true);

        for (int i = 0; i < 50; i++) {
            assertThat(limiter.tryAcquire(null, "POST")).isTrue();
            assertThat(limiter.tryAcquire("", "POST")).isTrue();
            assertThat(limiter.tryAcquire("   ", "POST")).isTrue();
        }
    }

    @Test
    void postAllowsExactlyThirtyThenDeniesTheThirtyFirst() {
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(() -> START, true);

        for (int i = 1; i <= 30; i++) {
            assertThat(limiter.tryAcquire(KEY, "POST"))
                    .as("POST attempt %d must be allowed", i)
                    .isTrue();
        }
        assertThat(limiter.tryAcquire(KEY, "POST")).as("31st POST must be denied").isFalse();
    }

    @Test
    void getAllowsExactlyThreeHundredThenDeniesTheThreeHundredFirst() {
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(() -> START, true);
        String key = "203.0.113.7|demo.example.com|GET /api/v1/public/careers";

        for (int i = 1; i <= 300; i++) {
            assertThat(limiter.tryAcquire(key, "GET"))
                    .as("GET attempt %d must be allowed", i)
                    .isTrue();
        }
        assertThat(limiter.tryAcquire(key, "GET")).as("301st GET must be denied").isFalse();
    }

    @Test
    void windowRollsOverAfterOneHourAndOneSecond() {
        FakeClock clock = new FakeClock();
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(clock::millis, true);

        for (int i = 0; i < 30; i++) {
            assertThat(limiter.tryAcquire(KEY, "POST")).isTrue();
        }
        assertThat(limiter.tryAcquire(KEY, "POST")).isFalse();

        clock.advance(Duration.ofHours(1).plusSeconds(1));
        for (int i = 0; i < 30; i++) {
            assertThat(limiter.tryAcquire(KEY, "POST"))
                    .as("POST attempt %d in the new window must be allowed", i + 1)
                    .isTrue();
        }
        assertThat(limiter.tryAcquire(KEY, "POST")).isFalse();
    }

    @Test
    void retryAfterIsPositiveWhenLimitedAndZeroForUnknownKey() {
        FakeClock clock = new FakeClock();
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(clock::millis, true);

        assertThat(limiter.retryAfterSeconds("unseen|key|POST /x")).isZero();

        for (int i = 0; i < 30; i++) {
            limiter.tryAcquire(KEY, "POST");
        }
        assertThat(limiter.tryAcquire(KEY, "POST")).isFalse();
        assertThat(limiter.retryAfterSeconds(KEY)).isEqualTo(3600);

        clock.advance(Duration.ofMinutes(30));
        assertThat(limiter.retryAfterSeconds(KEY)).isEqualTo(1800);
    }

    @Test
    void keysAreIndependentPerEndpoint() {
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(() -> START, true);
        String other = "203.0.113.7|demo.example.com|POST /api/v1/public/careers/apply";

        for (int i = 0; i < 30; i++) {
            assertThat(limiter.tryAcquire(KEY, "POST")).isTrue();
        }
        assertThat(limiter.tryAcquire(KEY, "POST")).isFalse();
        assertThat(limiter.tryAcquire(other, "POST")).isTrue();
    }

    @Test
    void unknownMethodFallsBackToPostBudget() {
        PublicEndpointRateLimiter limiter = new PublicEndpointRateLimiter(() -> START, true);
        String key = "203.0.113.7|demo.example.com|PROPFIND /api/v1/public/x";

        for (int i = 0; i < 30; i++) {
            assertThat(limiter.tryAcquire(key, "PROPFIND")).isTrue();
        }
        assertThat(limiter.tryAcquire(key, "PROPFIND")).isFalse();
    }
}
