package com.workzenhr.modules.auth.application;

import java.util.Optional;

/**
 * Request-scoped holder for the session resolved by the auth filter
 * (ThreadLocal, set before the chain runs and cleared in a {@code finally}).
 *
 * <p>Temporary-transport limitation: one header token means one active
 * session per request in this wave. {@link CurrentUser} carries the scope, so
 * {@code CurrentUserProvider} can still answer both tenant and platform
 * queries correctly (the other domain simply resolves empty). The cookie
 * wave (separate tenant/platform cookies, as in TS) will widen this holder
 * to two scoped entries.
 */
public final class SessionContextHolder {

    private static final ThreadLocal<CurrentUser> CURRENT_USER = new ThreadLocal<>();
    private static final ThreadLocal<String> CURRENT_SESSION_ID = new ThreadLocal<>();

    private SessionContextHolder() {
    }

    /** Populates the holder for the current request/thread. */
    public static void set(CurrentUser user, String sessionId) {
        if (user == null) {
            clear();
            return;
        }
        CURRENT_USER.set(user);
        if (sessionId == null) {
            CURRENT_SESSION_ID.remove();
        } else {
            CURRENT_SESSION_ID.set(sessionId);
        }
    }

    /** The resolved identity of this request, if a valid session was presented. */
    public static Optional<CurrentUser> currentUser() {
        return Optional.ofNullable(CURRENT_USER.get());
    }

    /** DB session id behind {@link #currentUser()}, if known. */
    public static Optional<String> currentSessionId() {
        return Optional.ofNullable(CURRENT_SESSION_ID.get());
    }

    /** Clears the holder (filter {@code finally}, logout). */
    public static void clear() {
        CURRENT_USER.remove();
        CURRENT_SESSION_ID.remove();
    }
}
