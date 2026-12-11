package com.workzenhr.modules.auth.api;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * Double-submit CSRF support for the cookie session transport.
 *
 * <p>The session cookie is a live credential, so a cookie-authenticated
 * mutation must also echo a CSRF token that only same-origin JavaScript can
 * read. At login the server sets a readable {@code workzenhr_csrf} cookie; the
 * client sends its value in the {@code X-CSRF-Token} header; the filter accepts
 * the request only when both match. Requests authenticated by the
 * {@code X-Session-Token} or {@code Authorization: Bearer} header are not
 * cookie-authenticated and are exempt (a browser cannot set those headers
 * cross-site without CORS preflight).
 */
public final class CsrfSupport {

    public static final String COOKIE_NAME = "workzenhr_csrf";
    public static final String HEADER_NAME = "X-CSRF-Token";
    public static final String SESSION_COOKIE_NAME = SessionCookieSupport.NAME;
    private static final Duration MAX_AGE = Duration.ofDays(30);
    private static final SecureRandom RANDOM = new SecureRandom();

    private CsrfSupport() {
    }

    /** Fresh 256-bit token, URL-safe without padding. */
    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static void writeCookie(HttpServletResponse response, String token, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(token, MAX_AGE, secure).toString());
    }

    public static void writeClearCookie(HttpServletResponse response, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO, secure).toString());
    }

    private static ResponseCookie cookie(String value, Duration maxAge, boolean secure) {
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(false)
                .secure(secure)
                .sameSite(SessionCookieSupport.SAME_SITE)
                .path(SessionCookieSupport.PATH)
                .maxAge(maxAge)
                .build();
    }

    /** True when the request is authenticated by the session cookie (not a header token). */
    public static boolean cookieAuthenticated(HttpServletRequest request) {
        String headerToken = request.getHeader(AuthSessionFilter.TOKEN_HEADER);
        if (headerToken != null && !headerToken.isBlank()) {
            return false;
        }
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return false;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (SESSION_COOKIE_NAME.equals(cookie.getName())
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isUnsafeMethod(String method) {
        return "POST".equalsIgnoreCase(method)
                || "PUT".equalsIgnoreCase(method)
                || "PATCH".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method);
    }

    /** Constant-time comparison of the header token with the CSRF cookie. */
    public static boolean tokenMatches(HttpServletRequest request) {
        String expected = cookieValue(request);
        String presented = request.getHeader(HEADER_NAME);
        if (expected == null || expected.isBlank() || presented == null || presented.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                presented.getBytes(StandardCharsets.UTF_8));
    }

    private static String cookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
