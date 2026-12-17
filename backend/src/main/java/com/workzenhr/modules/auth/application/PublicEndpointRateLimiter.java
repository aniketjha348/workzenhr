package com.workzenhr.modules.auth.application;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Per-method fixed-window throttle for the unauthenticated {@code /api/v1/public/**}
 * surface (demo requests, careers listing/apply), closing the cross-module gap
 * the ported controllers still document as TODO.
 *
 * <p>The key is {@code clientIp|METHOD path} (never the attacker-controlled
 * Host header, which a caller could rotate to mint fresh budgets), so one
 * noisy client cannot spend another endpoint's budget. The client IP is the
 * container-resolved {@code getRemoteAddr()} (see
 * {@code PublicEndpointRateLimitFilter.clientIp}): with
 * {@code server.forward-headers-strategy: native} in the prod profile that
 * is the real client IP behind the trusted proxy, and a direct client
 * cannot spoof it via {@code X-Forwarded-For}.
 *
 * <p>When a {@link StringRedisTemplate} bean is present (configured via
 * {@code spring.data.redis.*}), attempts are counted in Redis with
 * {@code INCR} + window TTL per key so the limit holds across replicas
 * (fixed-window bucketing, same contract as {@code LoginRateLimiter}). Any
 * Redis failure falls back to the in-memory sliding-window store for that
 * call (fail-to-local, never fail-open). Without Redis the limiter stays
 * in-memory with a bounded map ({@link #MAX_KEYS}) and opportunistic
 * eviction.
 */
@Component
public class PublicEndpointRateLimiter {

    private static final String REDIS_KEY_PREFIX = "workzenhr:public-rate:";

    /** Per-method budget within one {@link #WINDOW}. GET is a read-only
     *  catalog (plans/careers) fetched once per marketing page view, so the
     *  budget must absorb a whole office behind one NAT IP. */
    private static final Map<String, Integer> MAX_ATTEMPTS = Map.of(
            "GET", 300,   // careers/pricing listing: 300/hour per IP+host+path
            "POST", 30);  // demo request + application: 30/hour

    private static final Duration WINDOW = Duration.ofHours(1);
    private static final int MAX_KEYS = 50_000;

    private final ConcurrentHashMap<String, Deque<Long>> attempts = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private final boolean enabled;
    private final StringRedisTemplate redisTemplate; // may be null -> in-memory only

    @Autowired
    public PublicEndpointRateLimiter(
            @Value("${workzenhr.rate-limit.public.enabled:true}") boolean enabled,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this(System::currentTimeMillis, enabled,
                redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable());
    }

    /** Test/direct construction: in-memory only (no Redis). */
    public PublicEndpointRateLimiter(boolean enabled) {
        this(System::currentTimeMillis, enabled, null);
    }

    PublicEndpointRateLimiter(LongSupplier clock, boolean enabled) {
        this(clock, enabled, null);
    }

    PublicEndpointRateLimiter(LongSupplier clock, boolean enabled, StringRedisTemplate redisTemplate) {
        this.clock = clock;
        this.enabled = enabled;
        this.redisTemplate = redisTemplate;
    }

    /** Records one attempt and reports whether it is allowed. */
    public boolean tryAcquire(String key, String method) {
        if (!enabled || key == null || key.isBlank()) {
            return true;
        }
        int max = maxFor(method);
        if (redisTemplate != null) {
            try {
                return tryAcquireRedis(key, max);
            } catch (RuntimeException ex) {
                // Redis unavailable: fall through to the in-memory store.
            }
        }
        if (attempts.size() > MAX_KEYS) {
            evictExpired();
        }
        long now = clock.getAsLong();
        long cutoff = now - WINDOW.toMillis();
        Deque<Long> hits = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (hits) {
            while (!hits.isEmpty() && hits.peekFirst() < cutoff) {
                hits.pollFirst();
            }
            if (hits.size() >= max) {
                return false;
            }
            hits.addLast(now);
            return true;
        }
    }

    /** Seconds until the oldest attempt leaves the window (0 when not limited). */
    public long retryAfterSeconds(String key) {
        if (key == null || key.isBlank()) {
            return 0;
        }
        if (redisTemplate != null) {
            try {
                long redisSeconds = retryAfterRedis(key);
                if (redisSeconds > 0) {
                    return redisSeconds;
                }
            } catch (RuntimeException ex) {
                // Fall through to the in-memory store.
            }
        }
        Deque<Long> hits = attempts.get(key);
        if (hits == null) {
            return 0;
        }
        synchronized (hits) {
            Long oldest = hits.peekFirst();
            if (oldest == null) {
                return 0;
            }
            long seconds = (oldest + WINDOW.toMillis() - clock.getAsLong() + 999) / 1000;
            return Math.max(seconds, 1);
        }
    }

    private static int maxFor(String method) {
        return MAX_ATTEMPTS.getOrDefault(method == null ? "" : method.toUpperCase(Locale.ROOT), 30);
    }

    private boolean tryAcquireRedis(String key, int max) {
        String redisKey = REDIS_KEY_PREFIX + key;
        Long count = redisTemplate.opsForValue().increment(redisKey);
        if (count == null) {
            return true;
        }
        if (count == 1L) {
            redisTemplate.expire(redisKey, WINDOW);
        } else {
            Long ttlSeconds = redisTemplate.getExpire(redisKey);
            if (ttlSeconds != null && ttlSeconds < 0) {
                // Self-heal a counter left without a TTL.
                redisTemplate.expire(redisKey, WINDOW);
            }
        }
        return count <= max;
    }

    private long retryAfterRedis(String key) {
        String redisKey = REDIS_KEY_PREFIX + key;
        Long ttlSeconds = redisTemplate.getExpire(redisKey);
        if (ttlSeconds == null || ttlSeconds <= 0) {
            return 0;
        }
        String value = redisTemplate.opsForValue().get(redisKey);
        if (value == null) {
            return 0;
        }
        long count;
        try {
            count = Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
        // The key embeds the method ("ip|host|METHOD path") so the budget
        // matches tryAcquire even though this method only takes the key.
        String method = methodOf(key);
        return count >= maxFor(method) ? Math.max(ttlSeconds, 1) : 0;
    }

    private static String methodOf(String key) {
        int pipe = key.lastIndexOf('|');
        String tail = pipe >= 0 ? key.substring(pipe + 1) : key;
        int space = tail.indexOf(' ');
        return space > 0 ? tail.substring(0, space) : "";
    }

    private void evictExpired() {
        long cutoff = clock.getAsLong() - WINDOW.toMillis();
        Iterator<Map.Entry<String, Deque<Long>>> it = attempts.entrySet().iterator();
        while (it.hasNext()) {
            Deque<Long> hits = it.next().getValue();
            synchronized (hits) {
                if (hits.isEmpty() || hits.peekLast() < cutoff) {
                    it.remove();
                }
            }
        }
    }
}
