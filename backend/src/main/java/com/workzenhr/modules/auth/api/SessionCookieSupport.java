package com.workzenhr.modules.auth.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * Single source of truth for the browser session-cookie transport
 * (master prompt §9/5.3): name exactly {@code workzenhr_session}, host-only
 * (no {@code Domain} attribute is ever set, so the cookie is scoped to the
 * exact host that set it), {@code HttpOnly}, {@code SameSite=Lax},
 * {@code Path=/}, {@code Max-Age} 30 days matching the fixed session expiry
 * minted by {@code SecureSessionTokenFactory} ({@code SESSION_TTL}).
 *
 * <p>{@code Secure} is set when the request itself is secure or carries
 * {@code X-Forwarded-Proto: https}. Trusted-proxy note:
 * {@code X-Forwarded-Proto} is honoured only because the production target
 * terminates TLS at Caddy, which sets/overwrites that header — the app must
 * not be exposed directly to clients who could spoof it. Over plain local
 * {@code http} the flag is omitted so the cookie still works in development.
 *
 * <p>CSRF: the Spring Security chain has CSRF disabled because the session is
 * stateless, but cookie-authenticated mutations are covered by the
 * double-submit token in {@link CsrfSupport}, enforced in
 * {@link ServerIdentityBoundaryFilter}.
 */
public final class SessionCookieSupport {

    public static final String NAME = "workzenhr_session";
    public static final String PATH = "/";
    public static final String SAME_SITE = "Lax";
    public static final Duration MAX_AGE = Duration.ofDays(30);

    private SessionCookieSupport() {
    }

    /** Session cookie carrying a freshly minted raw token (never a hash). */
    public static ResponseCookie sessionCookie(String token, boolean secure) {
        return ResponseCookie.from(NAME, token)
                .httpOnly(true)
                .secure(secure)
                .sameSite(SAME_SITE)
                .path(PATH)
                .maxAge(MAX_AGE)
                .build();
    }

    /**
     * Clearing cookie for logout: same name/path/{@code HttpOnly}/
     * {@code SameSite} (and {@code Secure} when applicable) with
     * {@code Max-Age=0} and an empty value, so browsers replace/delete the
     * stored cookie. No {@code Domain} — host-only, like the session cookie.
     */
    public static ResponseCookie clearCookie(boolean secure) {
        return ResponseCookie.from(NAME, "")
                .httpOnly(true)
                .secure(secure)
                .sameSite(SAME_SITE)
                .path(PATH)
                .maxAge(Duration.ZERO)
                .build();
    }

    public static void writeSessionCookie(HttpServletResponse response, String token, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, sessionCookie(token, secure).toString());
    }

    public static void writeClearCookie(HttpServletResponse response, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, clearCookie(secure).toString());
    }

    /**
     * Whether the session cookie should carry {@code Secure} for this
     * request: direct TLS, or the trusted proxy's forwarded proto is
     * {@code https} (see the class-level trusted-proxy note).
     */
    public static boolean isSecureRequest(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        if (request.isSecure()) {
            return true;
        }
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        return forwardedProto != null && "https".equalsIgnoreCase(forwardedProto.trim());
    }
}
