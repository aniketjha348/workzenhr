package com.workzenhr.modules.auth.application;

import java.time.Duration;

/**
 * Session-token port for the opaque DB-session mechanism decided in the
 * foundation auth wave: the client holds a random token, the database stores
 * only its SHA-256 hex digest on the {@code Session} row. Fixed expiry is
 * minted by the login flows from {@link #timeToLive()} (no sliding renewal in
 * this wave).
 */
public interface SessionTokenFactory {

    /** A fresh opaque token (32 random bytes, Base64Url without padding). */
    String newToken();

    /** SHA-256 hex digest of a presented token — the only form ever stored. */
    String hashToken(String token);

    /** Fixed session lifetime from creation (30 days in this wave). */
    Duration timeToLive();
}
