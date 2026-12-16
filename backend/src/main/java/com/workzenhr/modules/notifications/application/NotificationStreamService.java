package com.workzenhr.modules.notifications.application;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Realtime notification push contract (server-sent events).
 *
 * <p>Port of the TS {@code core-notify} contract: the browser holds one
 * {@code text/event-stream} connection per signed-in user; producers persist
 * the notification row first and only then push a {@code notification} event
 * (best-effort — a push can never break or roll back the producer).
 *
 * <p>Streams are scoped by {@code (tenantId, userId)}: a caller can only ever
 * subscribe to, and receive, its own notifications. The subscription never
 * accepts a client-supplied identity — the controller derives both ids from
 * the authenticated session.
 */
public interface NotificationStreamService {

    /**
     * Registers a new SSE stream for the given user.
     *
     * <p>Contract preserved from TS: at most {@value #MAX_STREAMS_PER_USER}
     * concurrent streams per user (the oldest is closed when the cap is
     * exceeded, so a reconnect storm can never exhaust memory), a
     * {@value #STREAM_TTL_MILLIS} lifetime (the browser reconnects), and a
     * {@value #HEARTBEAT_MILLIS} heartbeat comment so proxies do not drop an
     * idle stream.
     */
    SseEmitter subscribe(String tenantId, String userId);

    /** Pushes one notification to every live stream of that user. Never throws. */
    void publish(String tenantId, String userId, NotificationDTO notification);

    /** Live stream count for one user (ops/tests; cheap). */
    int activeStreamCount(String tenantId, String userId);

    /** Total live streams across all users (ops/tests). */
    int activeStreamCount();

    /** Maximum concurrent streams per user before the oldest is evicted. */
    int MAX_STREAMS_PER_USER = 5;

    /** Stream lifetime in milliseconds (10 minutes, then the client reconnects). */
    long STREAM_TTL_MILLIS = 10L * 60L * 1000L;

    /** Heartbeat interval in milliseconds (25 seconds, as in TS). */
    long HEARTBEAT_MILLIS = 25L * 1000L;
}
