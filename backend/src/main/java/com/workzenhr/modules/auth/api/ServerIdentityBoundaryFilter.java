package com.workzenhr.modules.auth.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.MediaType;
import com.workzenhr.platform.tenant.HostnameNormalizer;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Identity boundary for the two authenticated API surfaces (master prompt §5.1,
 * §5.3, §8, §22).
 *
 * <p>Runs immediately after {@link AuthSessionFilter} inside the security
 * chain, so it sees the server-resolved session and the host-derived
 * {@link TenantContext} bound by {@code TenantResolutionFilter}.
 *
 * <p>What it guarantees:
 * <ol>
 *   <li>{@code /api/v1/tenant/**} requires an authenticated {@link SessionScope#TENANT}
 *       session (401 without one, 403 for a platform session).</li>
 *   <li>The host-resolved tenant must exist and match the session's tenant —
 *       a tenant-A session replayed on tenant-B's host is rejected (403), as is
 *       an unresolvable host on a tenant route.</li>
 *   <li>Only an {@code ACTIVE} tenant may use tenant APIs.</li>
 *   <li>{@code /api/v1/platform/**} requires a {@link SessionScope#PLATFORM}
 *       session, so tenant credentials never reach the platform console.</li>
 *   <li>Client-supplied {@code X-Tenant-Id}, {@code X-Actor-Email} and
 *       {@code X-Actor-Role} headers are rewritten from the session on tenant
 *       routes. Controllers that still read those headers therefore cannot be
 *       spoofed: a request claiming another tenant's id is served the
 *       session's tenant instead. (Controllers should still migrate to the
 *       providers; this filter is the backstop, not the destination.)</li>
 *   <li>When the platform maintenance switch is on, tenant APIs answer 503
 *       {@code MAINTENANCE_MODE} (with the platform message) for every session
 *       except {@code "*"} holders, matching the TS wildcard bypass. Platform
 *       APIs and auth (session) endpoints stay reachable so the banner can be
 *       shown and maintenance can be turned off. An unavailable settings
 *       source fails closed with 503 {@code MAINTENANCE_CHECK_UNAVAILABLE};
 *       an empty settings result means "no slice wired" and does not block.</li>
 * </ol>
 *
 * <p>Responses use the shared {@link ApiResponse} envelope and never echo the
 * supplied host or header values.
 */
@Component
public class ServerIdentityBoundaryFilter extends OncePerRequestFilter {

    private static final String TENANT_PREFIX = "/api/v1/tenant";
    private static final String PLATFORM_PREFIX = "/api/v1/platform";
    private static final String AUTH_PREFIX = "/api/v1/auth";
    private static final String TENANT_ID_HEADER = "X-Tenant-Id";
    private static final String ACTOR_EMAIL_HEADER = "X-Actor-Email";
    private static final String ACTOR_ROLE_HEADER = "X-Actor-Role";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String adminHost;
    private final TenantApiEntitlementPort tenantApiEntitlementPort;
    private PlatformSettingsPort platformSettingsPort; // optional (tests/embedding)

    /** Production constructor: entitlement enforcement is part of the HTTP boundary. */
    @Autowired
    public ServerIdentityBoundaryFilter(
            @Value("${workzenhr.tenant.admin-host:admin.example.com}") String adminHost,
            TenantApiEntitlementPort tenantApiEntitlementPort) {
        this.adminHost = adminHost;
        this.tenantApiEntitlementPort = tenantApiEntitlementPort;
    }

    /** SEC-02 maintenance gate source; absent = no maintenance check (legacy wiring). */
    @Autowired(required = false)
    public void setPlatformSettingsPort(PlatformSettingsPort platformSettingsPort) {
        this.platformSettingsPort = platformSettingsPort;
    }

    /** Compatibility constructor for isolated boundary tests without billing wiring. */
    ServerIdentityBoundaryFilter(String adminHost) {
        this(adminHost, null);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = pathOf(request);
        boolean tenantApi = path.equals(TENANT_PREFIX) || path.startsWith(TENANT_PREFIX + "/");
        boolean platformApi = path.equals(PLATFORM_PREFIX) || path.startsWith(PLATFORM_PREFIX + "/");
        boolean authApi = path.equals(AUTH_PREFIX) || path.startsWith(AUTH_PREFIX + "/");
        if (!tenantApi && !platformApi) {
            // Auth mutations (logout, change-password, MFA, resend-verification)
            // are cookie-authenticated too: a cross-site form must not be able
            // to act on a live session. Login/signup carry no session cookie,
            // so they stay exempt (CsrfSupport.cookieAuthenticated is false).
            if (authApi && isCsrfViolation(request)) {
                reject(response, 403, "CSRF_TOKEN_INVALID", "Missing or invalid CSRF token.");
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        Optional<CurrentUser> found = SessionContextHolder.currentUser();
        if (found.isEmpty()) {
            reject(response, 401, "UNAUTHENTICATED", "Authentication is required.");
            return;
        }
        CurrentUser user = found.get();

        if (tenantApi) {
            if (user.scope() != SessionScope.TENANT || user.tenantId() == null) {
                reject(response, 403, "FORBIDDEN", "A tenant session is required for this endpoint.");
                return;
            }
            Optional<TenantContext> tenant = TenantContextHolder.get();
            if (tenant.isEmpty()) {
                reject(response, 403, "TENANT_NOT_RESOLVED",
                        "This endpoint is only available on a tenant host.");
                return;
            }
            if (!tenant.get().tenantId().equals(user.tenantId())) {
                reject(response, 403, "TENANT_MISMATCH",
                        "This session does not belong to this tenant.");
                return;
            }
            if (!"ACTIVE".equals(tenant.get().status())) {
                reject(response, 403, "TENANT_INACTIVE", "This tenant is not active.");
                return;
            }
            if (isCsrfViolation(request)) {
                reject(response, 403, "CSRF_TOKEN_INVALID", "Missing or invalid CSRF token.");
                return;
            }
            if (!user.emailVerified() && user.emailVerificationDelivered()) {
                reject(response, 403, "EMAIL_VERIFICATION_REQUIRED",
                        "Verify your email address before accessing your workspace.");
                return;
            }
            MaintenanceGate maintenance = maintenanceGate(user);
            if (maintenance != null) {
                reject(response, 503, maintenance.code(), maintenance.message());
                return;
            }
            if (tenantApiEntitlementPort != null) {
                try {
                    Optional<TenantApiEntitlementPort.Denial> denial =
                            tenantApiEntitlementPort.denialFor(user.tenantId(), path);
                    if (denial.isPresent()) {
                        TenantApiEntitlementPort.Denial decision = denial.get();
                        reject(response, 403, decision.code(), decision.message());
                        return;
                    }
                } catch (RuntimeException ex) {
                    // Never bypass a plan check because billing/entitlement
                    // storage is unavailable. This is a temporary dependency
                    // failure, not evidence that the tenant is entitled.
                    org.slf4j.LoggerFactory.getLogger(ServerIdentityBoundaryFilter.class)
                            .warn("Tenant entitlement check unavailable tenantId={}", user.tenantId(), ex);
                    reject(response, 503, "ENTITLEMENT_CHECK_UNAVAILABLE",
                            "Workspace access could not be verified. Please retry.");
                    return;
                }
            }
            filterChain.doFilter(new ActorHeaderRequest(request, user), response);
            return;
        }

        if (user.scope() != SessionScope.PLATFORM) {
            reject(response, 403, "FORBIDDEN", "A platform session is required for this endpoint.");
            return;
        }
        if (!HostnameNormalizer.isAdminHost(request.getServerName(), adminHost)) {
            reject(response, 403, "ADMIN_HOST_REQUIRED",
                    "Platform endpoints are only served on the admin host.");
            return;
        }
        if (isCsrfViolation(request)) {
            reject(response, 403, "CSRF_TOKEN_INVALID", "Missing or invalid CSRF token.");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isCsrfViolation(HttpServletRequest request) {
        return CsrfSupport.isUnsafeMethod(request.getMethod())
                && CsrfSupport.cookieAuthenticated(request)
                && !CsrfSupport.tokenMatches(request);
    }

    /**
     * Platform maintenance gate for tenant APIs (SEC-02): null = allowed.
     * Wildcard sessions bypass (TS parity); an unavailable settings source
     * fails closed; an empty result means "no maintenance slice wired".
     */
    private MaintenanceGate maintenanceGate(CurrentUser user) {
        if (platformSettingsPort == null) {
            return null;
        }
        Optional<PlatformSettingsData> settings;
        try {
            settings = platformSettingsPort.currentSettings();
        } catch (RuntimeException ex) {
            org.slf4j.LoggerFactory.getLogger(ServerIdentityBoundaryFilter.class)
                    .warn("Maintenance state unavailable tenantId={}", user.tenantId(), ex);
            return new MaintenanceGate("MAINTENANCE_CHECK_UNAVAILABLE",
                    "Workspace access could not be verified. Please retry.");
        }
        if (settings.isEmpty() || !Boolean.TRUE.equals(settings.get().maintenanceEnabled())) {
            return null;
        }
        List<String> permissions = user.permissions();
        if (permissions != null && permissions.contains("*")) {
            return null;
        }
        String message = settings.get().maintenanceMessage();
        return new MaintenanceGate("MAINTENANCE_MODE",
                message == null || message.isBlank()
                        ? "WorkzenHR is temporarily unavailable for maintenance. Please retry shortly."
                        : message);
    }

    /** A maintenance rejection (code + client message); null means allowed. */
    private record MaintenanceGate(String code, String message) {
    }

    private static String pathOf(HttpServletRequest request) {
        // Container-normalized servlet path (percent-decoded, path params
        // stripped by Tomcat): boundary classification must match what
        // Spring routing sees, otherwise an encoded URI (/api/v1/%74enant/...)
        // reaches a tenant controller without any boundary checks.
        String servletPath = request.getServletPath();
        if (servletPath != null && !servletPath.isBlank()) {
            return servletPath;
        }
        String uri = request.getRequestURI();
        return uri == null ? "" : uri;
    }

    private void reject(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), new ApiResponse<>(false, null, message, code));
    }

    /** Rewrites the three legacy actor headers from the authenticated session. */
    private static final class ActorHeaderRequest extends HttpServletRequestWrapper {

        private final String tenantId;
        private final String email;
        private final String role;

        ActorHeaderRequest(HttpServletRequest request, CurrentUser user) {
            super(request);
            this.tenantId = user.tenantId();
            this.email = user.email();
            this.role = user.role();
        }

        private static boolean isActorHeader(String name) {
            if (name == null) {
                return false;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.equals("x-tenant-id") || lower.equals("x-actor-email")
                    || lower.equals("x-actor-role");
        }

        @Override
        public String getHeader(String name) {
            if (name == null) {
                return null;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            return switch (lower) {
                case "x-tenant-id" -> tenantId;
                case "x-actor-email" -> email;
                case "x-actor-role" -> role;
                default -> super.getHeader(name);
            };
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (isActorHeader(name)) {
                String value = getHeader(name);
                return value == null
                        ? Collections.emptyEnumeration()
                        : Collections.enumeration(List.of(value));
            }
            return super.getHeaders(name);
        }
    }
}
