package com.workzenhr.modules.auth.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.auth.application.PublicEndpointRateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies {@link PublicEndpointRateLimiter} to {@code /api/v1/public/**}.
 *
 * <p>Registered inside the security chain after the identity boundary
 * filters (public routes never need a session, but the chain is the single
 * deterministic place filters run). Denied requests get a 429 with the shared
 * error shape and a {@code Retry-After} hint, matching
 * {@link AuthRateLimitFilter}.
 */
@Component
public class PublicEndpointRateLimitFilter extends OncePerRequestFilter {

    private static final String PUBLIC_PREFIX = "/api/v1/public";

    private final PublicEndpointRateLimiter limiter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * The limiter is taken through an {@link ObjectProvider} so a slice test or
     * minimal deployment that scans this filter without registering the
     * service still starts — with no limiter bean the filter is a pass-through.
     */
    public PublicEndpointRateLimitFilter(ObjectProvider<PublicEndpointRateLimiter> limiter) {
        this.limiter = limiter.getIfAvailable();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // Container-normalized path (see AuthRateLimitFilter): encoded URIs
        // must not evade the public-surface throttle.
        String servletPath = request.getServletPath();
        String path = servletPath != null && !servletPath.isBlank()
                ? servletPath
                : request.getRequestURI();
        boolean isPublic = path != null
                && (path.equals(PUBLIC_PREFIX) || path.startsWith(PUBLIC_PREFIX + "/"));
        if (!isPublic || limiter == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = clientIp(request) + "|" + hostOf(request) + "|"
                + request.getMethod().toUpperCase(Locale.ROOT) + " " + path;
        if (!limiter.tryAcquire(key, request.getMethod())) {
            long retryAfter = limiter.retryAfterSeconds(key);
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(Math.max(retryAfter, 1)));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), Map.of(
                    "success", false,
                    "errorCode", "RATE_LIMITED",
                    "error", "Too many requests. Please retry later."));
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
        return host == null || host.isBlank() ? "unknown" : host.toLowerCase(Locale.ROOT);
    }
}
