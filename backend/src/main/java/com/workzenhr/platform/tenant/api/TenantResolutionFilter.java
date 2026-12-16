package com.workzenhr.platform.tenant.api;

import com.workzenhr.platform.tenant.HttpRequestScope;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantNotResolvedException;
import com.workzenhr.platform.tenant.TenantResolver;
import com.workzenhr.platform.tenant.TrustedUnscopedRequest;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;

/**
 * Binds the host-derived {@link com.workzenhr.platform.tenant.TenantContext} to
 * {@link TenantContextHolder} for the duration of the request.
 *
 * <p>Complementary to {@code AuthSessionFilter}: that filter binds tenant
 * from the authenticated session row; this filter provides the pre-auth /
 * public {@code host -> tenant} context (master prompt §5.1). Neither
 * filter blocks in this wave.
 *
 * <p>Host source: {@link HttpServletRequest#getServerName()} — the
 * servlet-container-parsed host. This filter deliberately never reads
 * {@code X-Forwarded-Host}: forwarded-host trust is a deployment concern,
 * decided only when the app sits behind a trusted proxy (Caddy per deploy)
 * whose forwarded-host handling is explicitly configured at the container /
 * proxy layer. Reading the header here directly would let any client
 * spoof a tenant host and poison resolution (§5.1 host-header poisoning).
 *
 * <p>Failure policy (this wave): an unresolvable host (public apex,
 * platform/admin host, unknown or malformed host) simply continues the
 * chain WITHOUT a bound tenant — public/platform routes must not break.
 * Enforcement (rejecting tenant routes on non-tenant hosts) lands in a
 * later wave. {@link TenantContextHolder#clear()} always runs in
 * {@code finally} so pooled servlet threads never leak a tenant into the
 * next request.
 */
@Component
public class TenantResolutionFilter extends OncePerRequestFilter {

    private final TenantResolver resolver;

    public TenantResolutionFilter(TenantResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver, "resolver must not be null");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        boolean trustedUnscoped = isDeferredResolutionPath(request);
        HttpRequestScope.enter();
        try {
            try {
                TenantContextHolder.set(resolver.resolve(request.getServerName()));
            } catch (TenantNotResolvedException e) {
                // No tenant bound: public/platform/apex hosts continue
                // without tenant context. Never block in this wave.
            }
            if (trustedUnscoped) {
                TrustedUnscopedRequest.enter();
            }
            filterChain.doFilter(request, response);
        } finally {
            if (trustedUnscoped) {
                TrustedUnscopedRequest.exit();
            }
            TenantContextHolder.clear();
            HttpRequestScope.exit();
        }
    }

    /**
     * Routes whose tenant is resolved inside the request (credential lookup)
     * and bound later with {@code TenantRlsBinder}. Everything else without a
     * session/host/machine tenant fails closed at transaction start.
     */
    static boolean isDeferredResolutionPath(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isBlank()) {
            path = request.getRequestURI();
        }
        if (path == null) {
            return false;
        }
        return path.equals("/api/v1/auth") || path.startsWith("/api/v1/auth/")
                || path.equals("/api/v1/public") || path.startsWith("/api/v1/public/");
    }
}
