package com.workzenhr.modules.auth.application;

import java.util.Optional;

/**
 * One-shot, request-thread hand-off of a freshly minted raw session token
 * from the application layer to the HTTP layer.
 *
 * <p>Why this exists: {@code AuthServiceImpl.createSession} receives the raw
 * token from {@link SessionTokenFactory#newToken()}, persists only its
 * SHA-256 digest on the {@code Session} row ({@code tokenHash}), and the
 * session DTOs deliberately carry no token (TS parity — the token travelled
 * in the httpOnly cookie). Without a hand-off the raw token would be lost
 * the moment it is hashed. The factory already returns the raw token to
 * {@code AuthServiceImpl}, so the smallest correct transport is for the
 * service to deposit it here and for {@code AuthController} to consume it
 * exactly once when writing the {@code workzenhr_session} cookie.
 *
 * <p>Lifecycle: set once by {@code AuthServiceImpl.createSession} after the
 * session row is saved; consumed by the controller on success and cleared
 * in a {@code finally} on every path that goes through the controller, so a
 * pooled servlet thread never leaks a token into the next request. The raw
 * token is never logged, persisted, or returned in a DTO body.
 *
 * <p>Password change does <b>not</b> mint: {@code changePassword} revokes the
 * user's other sessions and keeps the current session (and therefore the
 * current token) valid, so the holder stays empty on that path and the
 * controller correctly sets no cookie there. Static {@code ThreadLocal}
 * mirrors {@link SessionContextHolder} — one request per thread in the
 * servlet model.
 */
public final class IssuedTokenHolder {

    private static final ThreadLocal<String> ISSUED_TOKEN = new ThreadLocal<>();

    private IssuedTokenHolder() {
    }

    /** Deposits a freshly minted raw token for the controller to consume once. */
    public static void set(String token) {
        if (token == null || token.isBlank()) {
            ISSUED_TOKEN.remove();
        } else {
            ISSUED_TOKEN.set(token);
        }
    }

    /** Returns and removes the deposited token, if any (one-shot read). */
    public static Optional<String> consume() {
        String token = ISSUED_TOKEN.get();
        ISSUED_TOKEN.remove();
        return Optional.ofNullable(token);
    }

    /** Drops any deposited token without using it (controller {@code finally}). */
    public static void clear() {
        ISSUED_TOKEN.remove();
    }
}
