package com.workzenhr.modules.auth.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.auth.application.LoginRateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Throttles the public sign-in surfaces by client IP + endpoint
 * (master prompt §9). Runs before session resolution so a flood never reaches
 * the password hasher; denied attempts get 429 with a stable error code and a
 * {@code Retry-After} hint.
 *
 * <p>Account-level lockout (N failures for one user id) lives with the auth
 * service's credential check ({@code AccountLockoutService}); this filter is
 * the pre-hash IP throttle in front of it. MFA confirm/disable and password
 * change are throttled too, so a hijacked session cannot brute-force a TOTP
 * code or a password at full speed.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> LIMITED_POST_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/platform-login",
            "/api/v1/auth/signup",
            "/api/v1/auth/razorpay-order",
            "/api/v1/auth/mfa/setup",
            "/api/v1/auth/mfa/confirm",
            "/api/v1/auth/mfa/disable",
            "/api/v1/auth/resend-verification",
            "/api/v1/auth/change-password",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            // Token-guessing surface (random tokens, but every other auth POST
            // is throttled) and the slug oracle the signup/login UX probes.
            "/api/v1/auth/verify-email",
            "/api/v1/auth/slug-check");

    /** Public GET lookups that leak tenant existence by slug - throttled too. */
    private static final Set<String> LIMITED_GET_PATHS = Set.of(
            "/api/v1/auth/workspace");

    private final LoginRateLimiter limiter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AuthRateLimitFilter(LoginRateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // Container-normalized path: encoded URIs (%6cogin) decode to the
        // limited route in Spring routing and must not evade the throttle.
        String servletPath = request.getServletPath();
        String path = servletPath != null && !servletPath.isBlank()
                ? servletPath
                : request.getRequestURI();
        boolean limited = "POST".equalsIgnoreCase(request.getMethod())
                ? LIMITED_POST_PATHS.contains(path)
                : "GET".equalsIgnoreCase(request.getMethod()) && LIMITED_GET_PATHS.contains(path);
        if (!limited) {
            filterChain.doFilter(request, response);
            return;
        }

        // Key is client IP + endpoint ONLY. The Host header is attacker-controlled
        // (a caller can send any Host to the same backend), so including it let a
        // single client mint a fresh budget per host value and bypass the throttle.
        String key = clientIp(request) + "|" + path;
        if (!limiter.tryAcquire(key)) {
            long retryAfter = limiter.retryAfterSeconds(key);
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(Math.max(retryAfter, 1)));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), Map.of(
                    "success", false,
                    "errorCode", "RATE_LIMITED",
                    "error", "Too many attempts. Please retry later."));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static String clientIp(HttpServletRequest request) {
        // Never trust X-Forwarded-For here: it is attacker-controlled on a
        // direct connection. With server.forward-headers-strategy: native
        // (prod profile) the container resolves the real client IP behind
        // the trusted proxy into remoteAddr; a direct client cannot spoof
        // it via headers.
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
