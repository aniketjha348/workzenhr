package com.workzenhr.modules.notifications.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * In-process {@link NotificationStreamService}.
 *
 * <p>Threading: one {@link CopyOnWriteArrayList} of streams per
 * {@code tenantId:userId} key inside a {@link ConcurrentHashMap}; every
 * mutation (subscribe/evict/remove) is serialised on that user's list, while
 * publishes iterate a snapshot and never block other users. A single daemon
 * scheduler sends the heartbeat and removes dead streams.
 *
 * <p>Multi-node note (honest): streams live in the JVM that accepted them.
 * With more than one backend replica, a notification produced on replica A is
 * only pushed to users connected to replica A; the browser's 5-minute polling
 * and reconnect-driven refetch reconcile the rest. A Redis pub/sub bridge is
 * the follow-up (the same pattern {@code LoginRateLimiter} already uses).
 */
@Service
public class NotificationStreamServiceImpl implements NotificationStreamService {

    private static final Logger log = LoggerFactory.getLogger(NotificationStreamServiceImpl.class);

    private final ObjectMapper objectMapper;
    private final Map<String, CopyOnWriteArrayList<Subscription>> streams = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler;

    public NotificationStreamServiceImpl(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "notification-sse-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        this.scheduler.scheduleAtFixedRate(
                this::heartbeat, HEARTBEAT_MILLIS, HEARTBEAT_MILLIS, TimeUnit.MILLISECONDS);
    }

    /** Test seam: overridden by tests to capture emitted events without an HTTP response. */
    protected SseEmitter createEmitter() {
        return new SseEmitter(STREAM_TTL_MILLIS);
    }

    @Override
    public SseEmitter subscribe(String tenantId, String userId) {
        SseEmitter emitter = createEmitter();
        Subscription subscription = new Subscription(emitter);
        String key = key(tenantId, userId);
        CopyOnWriteArrayList<Subscription> userStreams =
                streams.computeIfAbsent(key, ignored -> new CopyOnWriteArrayList<>());

        emitter.onCompletion(() -> remove(key, subscription));
        emitter.onTimeout(() -> {
            subscription.close();
            remove(key, subscription);
        });
        emitter.onError(error -> {
            subscription.markClosed();
            remove(key, subscription);
        });

        synchronized (userStreams) {
            // Cap per user: evict the oldest stream so a reconnect storm can
            // never grow memory without bound (TS per-user cap behaviour).
            while (userStreams.size() >= MAX_STREAMS_PER_USER) {
                Subscription oldest = userStreams.remove(0);
                oldest.close();
            }
            userStreams.add(subscription);
        }

        try {
            emitter.send(SseEmitter.event().name("connected").data("{\"stream\":\"ok\"}"));
        } catch (IOException | IllegalStateException e) {
            // Client already gone; drop it and let the browser reconnect.
            subscription.markClosed();
            remove(key, subscription);
        }
        return emitter;
    }

    @Override
    public void publish(String tenantId, String userId, NotificationDTO notification) {
        if (tenantId == null || userId == null || notification == null) {
            return;
        }
        List<Subscription> targets = streams.get(key(tenantId, userId));
        if (targets == null || targets.isEmpty()) {
            return; // nobody listening — the inbox query is the source of truth
        }
        final String payload;
        try {
            payload = objectMapper.writeValueAsString(notification);
        } catch (Exception e) {
            log.warn("notifications: cannot serialise push payload for user {}", userId, e);
            return;
        }
        String eventId = notification.id();
        for (Subscription subscription : targets) {
            if (subscription.isClosed()) {
                continue;
            }
            try {
                SseEmitter.SseEventBuilder event = SseEmitter.event()
                        .name("notification")
                        .data(payload);
                if (eventId != null) {
                    event.id(eventId);
                }
                subscription.emitter().send(event);
            } catch (IOException | IllegalStateException e) {
                // Dead stream: never let a push break the producer.
                subscription.markClosed();
                remove(key(tenantId, userId), subscription);
            }
        }
    }

    @Override
    public int activeStreamCount(String tenantId, String userId) {
        List<Subscription> targets = streams.get(key(tenantId, userId));
        if (targets == null) {
            return 0;
        }
        int live = 0;
        for (Subscription subscription : targets) {
            if (!subscription.isClosed()) {
                live++;
            }
        }
        return live;
    }

    @Override
    public int activeStreamCount() {
        int live = 0;
        for (List<Subscription> list : streams.values()) {
            for (Subscription subscription : list) {
                if (!subscription.isClosed()) {
                    live++;
                }
            }
        }
        return live;
    }

    /** Sends a comment line to every stream; dead streams are dropped. */
    void heartbeat() {
        for (Map.Entry<String, CopyOnWriteArrayList<Subscription>> entry : streams.entrySet()) {
            for (Subscription subscription : entry.getValue()) {
                if (subscription.isClosed()) {
                    remove(entry.getKey(), subscription);
                    continue;
                }
                try {
                    subscription.emitter().send(SseEmitter.event().comment("keepalive"));
                } catch (IOException | IllegalStateException e) {
                    subscription.markClosed();
                    remove(entry.getKey(), subscription);
                }
            }
            CopyOnWriteArrayList<Subscription> remaining = streams.get(entry.getKey());
            if (remaining != null && remaining.isEmpty()) {
                streams.remove(entry.getKey(), remaining);
            }
        }
        reapClosed();
    }

    private void reapClosed() {
        for (Map.Entry<String, CopyOnWriteArrayList<Subscription>> entry : streams.entrySet()) {
            CopyOnWriteArrayList<Subscription> list = entry.getValue();
            List<Subscription> dead = new ArrayList<>();
            for (Subscription subscription : list) {
                if (subscription.isClosed()) {
                    dead.add(subscription);
                }
            }
            if (!dead.isEmpty()) {
                list.removeAll(dead);
            }
            if (list.isEmpty()) {
                streams.remove(entry.getKey(), list);
            }
        }
    }

    private void remove(String key, Subscription subscription) {
        CopyOnWriteArrayList<Subscription> list = streams.get(key);
        if (list == null) {
            return;
        }
        list.remove(subscription);
        if (list.isEmpty()) {
            streams.remove(key, list);
        }
    }

    private static String key(String tenantId, String userId) {
        return (tenantId == null ? "" : tenantId) + ":" + (userId == null ? "" : userId);
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
        for (CopyOnWriteArrayList<Subscription> list : streams.values()) {
            for (Subscription subscription : list) {
                subscription.close();
            }
        }
        streams.clear();
    }

    /** One live stream; {@code closed} guards against double-complete races. */
    private static final class Subscription {

        private final SseEmitter emitter;
        private volatile boolean closed;

        private Subscription(SseEmitter emitter) {
            this.emitter = emitter;
        }

        private SseEmitter emitter() {
            return emitter;
        }

        private boolean isClosed() {
            return closed;
        }

        private void markClosed() {
            closed = true;
        }

        private void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // already completed by the container
            }
        }
    }
}
