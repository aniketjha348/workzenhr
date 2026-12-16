package com.workzenhr.modules.auth.application;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-method fixed-window throttle for the unauthenticated {@code /api/v1/public/**}
 * surface (demo requests, careers listing/apply), closing the cross-module gap
 * the ported controllers still document as TODO.
 *
 * <p>The key is {@code clientIp|host|METHOD path}, so one noisy client or one
 * tenant site cannot spend another endpoint's budget. The client IP is the
 * container-resolved {@code getRemoteAddr()} (see
 * {@code PublicEndpointRateLimitFilter.clientIp}): with
 * {@code server.forward-headers-strategy: native} in the prod profile that
 * is the real client IP behind the trusted proxy, and a direct client
 * cannot spoof it via {@code X-Forwarded-For}.
 *
 * <p>Deliberately in-memory: this surface is low-volume and the inherited
 * requirement is spam suppression, not billing-grade quota. The map stays
 * bounded by {@link #MAX_KEYS} with opportunistic eviction, mirroring
 * {@code LoginRateLimiter}'s memory fallback. A Redis store is only warranted
 * once the public surface becomes multi-node critical.
 */
@Component
public class PublicEndpointRateLimiter {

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

    @Autowired
    public PublicEndpointRateLimiter(
            @Value("${workzenhr.rate-limit.public.enabled:true}") boolean enabled) {
        this(System::currentTimeMillis, enabled);
    }

    PublicEndpointRateLimiter(LongSupplier clock, boolean enabled) {
        this.clock = clock;
        this.enabled = enabled;
    }

    /** Records one attempt and reports whether it is allowed. */
    public boolean tryAcquire(String key, String method) {
        if (!enabled || key == null || key.isBlank()) {
            return true;
        }
        int max = MAX_ATTEMPTS.getOrDefault(method == null ? "" : method.toUpperCase(Locale.ROOT), 30);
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
