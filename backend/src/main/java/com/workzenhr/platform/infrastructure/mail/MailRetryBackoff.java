package com.workzenhr.platform.infrastructure.mail;

import java.time.Duration;

/**
 * Retry schedule for queued mail: exponential from 5 minutes, capped at 6
 * hours, with a terminal attempt cap. Pure maths, shared by the store (which
 * schedules the next attempt) and the worker (which decides when to give up).
 */
public final class MailRetryBackoff {

    /** Total delivery attempts before a row is marked FAILED. */
    public static final int MAX_ATTEMPTS = 8;

    private static final Duration BASE = Duration.ofMinutes(5);
    private static final Duration MAX = Duration.ofHours(6);

    private MailRetryBackoff() {
        throw new AssertionError("utility class");
    }

    /**
     * Delay before the next attempt after {@code attemptsAlreadyMade}
     * attempts: 5m, 10m, 20m, ... capped at 6h. Non-positive input behaves
     * like the first attempt.
     */
    public static Duration delayFor(int attemptsAlreadyMade) {
        int attempt = Math.max(1, attemptsAlreadyMade);
        // Cap the shift so the multiplication cannot overflow.
        int shift = Math.min(attempt - 1, 7);
        Duration delay = BASE.multipliedBy(1L << shift);
        return delay.compareTo(MAX) > 0 ? MAX : delay;
    }
}
