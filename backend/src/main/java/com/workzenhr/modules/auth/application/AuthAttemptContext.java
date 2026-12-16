package com.workzenhr.modules.auth.application;

/**
 * Per-attempt HTTP facts the TS auth routes pass into their services:
 * the {@code Host} header (workspace slug / surface binding is derived from
 * it server-side, never from the body), the client IP (rate-limit and
 * lockout keys) and the user agent (stored on the session row). Any field
 * may be {@code null} when the client did not send it.
 */
public record AuthAttemptContext(
        String host,
        String ip,
        String userAgent
) {
}
