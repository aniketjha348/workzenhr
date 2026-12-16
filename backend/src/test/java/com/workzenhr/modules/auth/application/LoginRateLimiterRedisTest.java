package com.workzenhr.modules.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * Wave X Redis store: INCR + TTL fixed window across (simulated) nodes,
 * retry-after from the Redis TTL once limited, and fail-to-local in-memory
 * fallback when Redis throws (never fail-open, never lock everyone out).
 */
class LoginRateLimiterRedisTest {

    private static final Instant START = Instant.parse("2026-12-09T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(15);

    /** Minimal fake Redis honouring INCR/GET/EXPIRE/TTL semantics. */
    private static final class FakeRedis {
        private final Map<String, Long> counters = new HashMap<>();
        private final Map<String, Long> ttlsSeconds = new HashMap<>();

        StringRedisTemplate template() {
            StringRedisTemplate template = mock(StringRedisTemplate.class);
            @SuppressWarnings("unchecked")
            ValueOperations<String, String> ops = mock(ValueOperations.class);
            when(template.opsForValue()).thenReturn(ops);
            when(ops.increment(anyString())).thenAnswer(invocation -> {
                String key = invocation.getArgument(0);
                long next = counters.getOrDefault(key, 0L) + 1;
                counters.put(key, next);
                return next;
            });
            when(ops.get(anyString())).thenAnswer(invocation -> {
                Long value = counters.get(invocation.getArgument(0));
                return value == null ? null : value.toString();
            });
            when(template.expire(anyString(), eq(WINDOW))).thenAnswer(invocation -> {
                ttlsSeconds.put(invocation.getArgument(0), WINDOW.getSeconds());
                return true;
            });
            when(template.getExpire(anyString())).thenAnswer(invocation ->
                    ttlsSeconds.getOrDefault(invocation.getArgument(0), -2L));
            return template;
        }
    }

    @Test
    void redisCounterLimitsAndRetryAfterUsesTtl() {
        FakeRedis fake = new FakeRedis();
        LoginRateLimiter limiter = new LoginRateLimiter(2, WINDOW,
                Clock.fixed(START, ZoneOffset.UTC), fake.template());

        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isTrue();
        assertThat(limiter.tryAcquire("1.2.3.4|acme|/login")).isFalse();

        // Limited: retry-after mirrors the window TTL set on the first hit.
        assertThat(limiter.retryAfterSeconds("1.2.3.4|acme|/login")).isEqualTo(900L);
        // Different key is unaffected.
        assertThat(limiter.retryAfterSeconds("9.9.9.9|acme|/login")).isZero();
    }

    @Test
    void twoInstancesSharingRedisShareTheLimit() {
        FakeRedis fake = new FakeRedis();
        StringRedisTemplate shared = fake.template();
        LoginRateLimiter nodeA = new LoginRateLimiter(2, WINDOW,
                Clock.fixed(START, ZoneOffset.UTC), shared);
        LoginRateLimiter nodeB = new LoginRateLimiter(2, WINDOW,
                Clock.fixed(START, ZoneOffset.UTC), shared);

        assertThat(nodeA.tryAcquire("k")).isTrue();
        assertThat(nodeB.tryAcquire("k")).isTrue();
        assertThat(nodeA.tryAcquire("k")).isFalse();
    }

    @Test
    void counterWithoutTtlIsRepairedInsteadOfThrottlingForever() {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        // Simulate a counter left behind by a crash between INCR and EXPIRE:
        // count is already past 1 and the key has no TTL (-1 means no expiry).
        when(ops.increment(anyString())).thenReturn(5L);
        when(template.getExpire(anyString())).thenReturn(-1L);
        when(template.expire(anyString(), eq(WINDOW))).thenReturn(true);

        LoginRateLimiter limiter = new LoginRateLimiter(10, WINDOW,
                Clock.fixed(START, ZoneOffset.UTC), template);

        assertThat(limiter.tryAcquire("k")).isTrue();
        org.mockito.Mockito.verify(template).expire("workzenhr:login-rate:k", WINDOW);
    }

    @Test
    void redisFailureFallsBackToInMemoryInsteadOfFailingOpen() {
        StringRedisTemplate broken = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(broken.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenThrow(new RuntimeException("redis down"));
        when(broken.getExpire(anyString())).thenThrow(new RuntimeException("redis down"));

        LoginRateLimiter limiter = new LoginRateLimiter(2, WINDOW,
                Clock.fixed(START, ZoneOffset.UTC), broken);

        // Still enforced by the local store: third attempt denied, not open.
        assertThat(limiter.tryAcquire("k")).isTrue();
        assertThat(limiter.tryAcquire("k")).isTrue();
        assertThat(limiter.tryAcquire("k")).isFalse();
        assertThat(limiter.retryAfterSeconds("k")).isGreaterThan(0);
    }
}
