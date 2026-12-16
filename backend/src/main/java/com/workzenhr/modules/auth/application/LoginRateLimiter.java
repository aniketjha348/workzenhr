package com.workzenhr.modules.auth.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Fixed-window attempt limiter for sign-in endpoints (master prompt §9).
 *
 * <p>Keeps a bounded deque of attempt timestamps per key (client IP + host +
 * endpoint) and denies once the window is full.
 *
 * <p><b>Redis-backed store (Wave X):</b> when a {@link StringRedisTemplate}
 * bean is present (spring-data-redis is on the classpath and configured via
 * {@code spring.data.redis.*}), attempts are counted in Redis with
 * {@code INCR} + window TTL per key, so the limit holds across nodes.
 * Semantics: fixed window (first attempt sets the TTL) instead of the
 * in-memory sliding deque — same {@code tryAcquire}/{@code retryAfterSeconds}
 * contract for callers, slightly stricter/coarser bucketing at window edges
 * (documented). Any Redis failure (connect refused, timeout, ...) falls
 * back to the in-memory deque for that call — fail-to-local rather than
 * fail-open (an auth throttle that opens fully when Redis is down would let
 * a flood through exactly when the system is stressed) and rather than
 * fail-closed (a Redis blip must not lock out every legitimate sign-in).
 * When no Redis template bean exists (tests, minimal deployments), the
 * limiter is purely in-memory exactly as before.
 */
@Component
public class LoginRateLimiter {

    private static final int MAX_KEYS = 10_000;
    private static final String REDIS_KEY_PREFIX = "workzenhr:login-rate:";

    private final int maxAttempts;
    private final Duration window;
    private final Clock clock;
    private final StringRedisTemplate redisTemplate; // may be null -> in-memory only
    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();

    @Autowired
    public LoginRateLimiter(
            @Value("${workzenhr.auth.rate-limit.max-attempts:10}") int maxAttempts,
            @Value("${workzenhr.auth.rate-limit.window:PT15M}") Duration window,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this(maxAttempts, window, Clock.systemUTC(),
                redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable());
    }

    LoginRateLimiter(int maxAttempts, Duration window, Clock clock) {
        this(maxAttempts, window, clock, null);
    }

    LoginRateLimiter(int maxAttempts, Duration window, Clock clock, StringRedisTemplate redisTemplate) {
        this.maxAttempts = maxAttempts <= 0 ? 10 : maxAttempts;
        this.window = window == null || window.isNegative() || window.isZero() ? Duration.ofMinutes(15) : window;
        this.clock = clock;
        this.redisTemplate = redisTemplate;
    }

    /** Records one attempt and reports whether it is allowed. */
    public boolean tryAcquire(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        if (redisTemplate != null) {
            try {
                return tryAcquireRedis(key);
            } catch (RuntimeException ex) {
                // Redis unavailable: fall through to the in-memory store.
            }
        }
        return tryAcquireMemory(key);
    }

    /** Seconds until the key's oldest attempt leaves the window (0 when not limited). */
    public long retryAfterSeconds(String key) {
        if (key == null || key.isBlank()) {
            return 0;
        }
        if (redisTemplate != null) {
            try {
                Long ttlSeconds = redisTemplate.getExpire(redisKey(key));
                if (ttlSeconds != null && ttlSeconds > 0) {
                    // Only meaningful once the counter is at/above the limit.
                    Long count = parseCount(redisTemplate.opsForValue().get(redisKey(key)));
                    if (count != null && count >= maxAttempts) {
                        return Math.max(ttlSeconds, 1);
                    }
                    return 0;
                }
                if (ttlSeconds != null) {
                    return 0; // key absent/expired in Redis -> not limited there
                }
            } catch (RuntimeException ex) {
                // Fall through to the in-memory store.
            }
        }
        return retryAfterMemory(key);
    }

    // -- Redis store ----------------------------------------------------------

    private boolean tryAcquireRedis(String key) {
        String redisKey = redisKey(key);
        Long count = redisTemplate.opsForValue().increment(redisKey);
        if (count == null) {
            return tryAcquireMemory(key);
        }
        if (count == 1L) {
            // First attempt in this window starts the TTL (fixed window).
            redisTemplate.expire(redisKey, window);
        } else {
            // Self-heal a counter left without a TTL (a crash between INCR
            // and EXPIRE, or a key written by an older build): without this
            // the key would throttle that client forever. A healthy key has a
            // positive TTL, so the window is never extended.
            Long ttlSeconds = redisTemplate.getExpire(redisKey);
            if (ttlSeconds != null && ttlSeconds < 0) {
                redisTemplate.expire(redisKey, window);
            }
        }
        return count <= maxAttempts;
    }

    private static Long parseCount(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String redisKey(String key) {
        return REDIS_KEY_PREFIX + key;
    }

    // -- In-memory store (fallback + no-Redis deployments) --------------------

    private boolean tryAcquireMemory(String key) {
        if (attempts.size() > MAX_KEYS) {
            evictExpired();
        }
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);
        Deque<Instant> hits = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (hits) {
            while (!hits.isEmpty() && hits.peekFirst().isBefore(cutoff)) {
                hits.pollFirst();
            }
            if (hits.size() >= maxAttempts) {
                return false;
            }
            hits.addLast(now);
            return true;
        }
    }

    private long retryAfterMemory(String key) {
        Deque<Instant> hits = attempts.get(key);
        if (hits == null) {
            return 0;
        }
        synchronized (hits) {
            Instant oldest = hits.peekFirst();
            if (oldest == null) {
                return 0;
            }
            Instant expiresAt = oldest.plus(window);
            long seconds = Duration.between(clock.instant(), expiresAt).getSeconds();
            return Math.max(seconds, 1);
        }
    }

    private void evictExpired() {
        Instant cutoff = clock.instant().minus(window);
        attempts.entrySet().removeIf(entry -> {
            Deque<Instant> hits = entry.getValue();
            synchronized (hits) {
                return hits.isEmpty() || hits.peekLast().isBefore(cutoff);
            }
        });
    }
}
