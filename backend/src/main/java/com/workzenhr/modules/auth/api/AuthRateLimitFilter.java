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
 * Throttles the public sign-in surfaces by client IP + host + endpoint
 * (master prompt §9). Runs before session resolution so a flood never reaches
 * the password hasher; denied attempts get 429 with a stable error code and a
 * {@code Retry-After} hint.
 *
 * <p>Account-level lockout (N failures for one user id) is not implemented
 * here: it belongs with the auth service's credential check and is listed as a
 * remaining §9 gap.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> LIMITED_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/platform-login",
            "/api/v1/auth/signup");

    private final LoginRateLimiter limiter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AuthRateLimitFilter(LoginRateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean limited = LIMITED_PATHS.contains(path)
                && "POST".equalsIgnoreCase(request.getMethod());
        if (!limited) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = clientIp(request) + "|" + hostOf(request) + "|" + path;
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

    private static String hostOf(HttpServletRequest request) {
        String host = request.getServerName();
        return host == null || host.isBlank() ? "unknown" : host.toLowerCase(java.util.Locale.ROOT);
    }
}
