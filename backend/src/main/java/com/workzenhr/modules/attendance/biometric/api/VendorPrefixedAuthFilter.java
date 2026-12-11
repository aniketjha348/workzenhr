package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService;
import com.workzenhr.modules.attendance.biometric.application.ConnectorTokenService;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.platform.tenant.MachineTenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Prefixed direct-push authentication (Wave BG): devices that accept a full
 * server base URL (Matrix COSEC configurable server address; ADMS firmwares
 * with a base-path field) push to
 * {@code /api/v1/vendors/{connectorToken}/...}. The path token is the
 * EXISTING connector bearer token (SHA-256 hash at rest) — tenant and
 * connector come only from the connector row.
 *
 * <p>Rejects use the vendor's own text shape (devices cannot parse the
 * shared JSON envelope): ADMS remainders ({@code /iclock...}) get HTTP 403
 * {@code ERROR}; Matrix remainders get HTTP 200 {@code status=0}. Runs after
 * {@link ConnectorAuthFilter} in the chain; like that filter it is NOT a
 * {@code @Component} (slice tests must not instantiate it) and its
 * registration bean is disabled (chain-only execution).
 */
public class VendorPrefixedAuthFilter extends OncePerRequestFilter {

    public static final String VENDOR_PREFIX = "/api/v1/vendors";

    private static final int BURST_CAPACITY = 600;
    private static final long REFILL_PER_SECOND = 60L;

    private final ObjectProvider<BiometricConnectorService> connectorServiceProvider;
    private final ConnectorTokenService tokenService;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public VendorPrefixedAuthFilter(ObjectProvider<BiometricConnectorService> connectorServiceProvider,
                                    ConnectorTokenService tokenService) {
        this.connectorServiceProvider = connectorServiceProvider;
        this.tokenService = tokenService;
    }

    /** Direct-instantiation constructor (tests / hand-built wiring). */
    public VendorPrefixedAuthFilter(BiometricConnectorService connectorService, ConnectorTokenService tokenService) {
        this(providerOf(connectorService), tokenService);
    }

    private static ObjectProvider<BiometricConnectorService> providerOf(BiometricConnectorService service) {
        return new ObjectProvider<>() {
            @Override public BiometricConnectorService getObject() { return service; }
            @Override public BiometricConnectorService getObject(Object... args) { return service; }
            @Override public BiometricConnectorService getIfAvailable() { return service; }
            @Override public BiometricConnectorService getIfUnique() { return service; }
            @Override public BiometricConnectorService getIfAvailable(
                    java.util.function.Supplier<BiometricConnectorService> supplier) { return service; }
            @Override public java.util.stream.Stream<BiometricConnectorService> orderedStream() {
                return service == null ? java.util.stream.Stream.empty() : java.util.stream.Stream.of(service);
            }
        };
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !(uri.equals(VENDOR_PREFIX) || uri.startsWith(VENDOR_PREFIX + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String remainder = remainderAfterToken(request.getRequestURI());
        String token = tokenSegment(request.getRequestURI());
        BiometricConnectorService service = connectorServiceProvider.getIfAvailable();
        if (service == null || token == null || token.isBlank()) {
            rejectVendor(response, remainder);
            return;
        }
        BiometricConnector connector;
        try {
            connector = service.authenticateByTokenHash(tokenService.hashToken(token)).orElse(null);
        } catch (RuntimeException ex) {
            connector = null;
        }
        if (connector == null) {
            rejectVendor(response, remainder);
            return;
        }
        if (!tryAcquire(connector.getId())) {
            response.setHeader("Retry-After", "1");
            rejectVendor(response, remainder);
            return;
        }
        MachineAuthContext machine = MachineAuthContext.of(connector.getTenantId(), connector.getId());
        MachineAuthContextHolder.set(machine);
        MachineTenantContextHolder.set(connector.getTenantId(), connector.getId());
        request.setAttribute("machineContext", machine);
        try {
            chain.doFilter(request, response);
        } finally {
            MachineTenantContextHolder.clear();
            MachineAuthContextHolder.clear();
        }
    }

    /** Vendor-shaped rejection: ADMS text ERROR/403, Matrix status=0/200. */
    static void rejectVendor(HttpServletResponse response, String remainder) throws IOException {
        boolean adms = remainder != null && remainder.startsWith("/iclock");
        response.setContentType(MediaType.TEXT_PLAIN_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (adms) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.getWriter().write("ERROR");
        } else {
            response.setStatus(HttpServletResponse.SC_OK);
            response.getWriter().write("status=0");
        }
    }

    static boolean isAdmsRemainder(String remainder) {
        return remainder != null && remainder.startsWith("/iclock");
    }

    /** Token path segment after {@code /api/v1/vendors/}, or null when absent. */
    static String tokenSegment(String uri) {
        if (uri == null) {
            return null;
        }
        String prefix = VENDOR_PREFIX + "/";
        if (!uri.startsWith(prefix)) {
            return null;
        }
        String rest = uri.substring(prefix.length());
        int slash = rest.indexOf('/');
        String token = slash >= 0 ? rest.substring(0, slash) : rest;
        return token.isBlank() ? null : token;
    }

    /** Path after the token segment (e.g. {@code /iclock/cdata}), "" when none. */
    static String remainderAfterToken(String uri) {
        if (uri == null) {
            return "";
        }
        String prefix = VENDOR_PREFIX + "/";
        if (!uri.startsWith(prefix)) {
            return "";
        }
        String rest = uri.substring(prefix.length());
        int slash = rest.indexOf('/');
        return slash >= 0 ? rest.substring(slash) : "";
    }

    private boolean tryAcquire(String connectorId) {
        Bucket bucket = buckets.computeIfAbsent(connectorId, id -> new Bucket());
        return bucket.tryAcquire();
    }

    /** Fixed-window-ish token bucket: refill {@code REFILL_PER_SECOND}/s up to burst capacity. */
    private static final class Bucket {
        private long tokens = BURST_CAPACITY;
        private long lastRefillNanos = System.nanoTime();

        synchronized boolean tryAcquire() {
            long now = System.nanoTime();
            long elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000L;
            if (elapsedSeconds > 0) {
                tokens = Math.min(BURST_CAPACITY, tokens + elapsedSeconds * REFILL_PER_SECOND);
                lastRefillNanos = now;
            }
            if (tokens <= 0) {
                return false;
            }
            tokens--;
            return true;
        }
    }
}
