package com.workzenhr.modules.attendance.biometric.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.ApiResponse;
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
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code /api/v1/device/**} (Wave BF); never registered as a servlet filter.
 *
 * <p>Bearer connector token -> SHA-256 hash -> connector row (ACTIVE only).
 * The resulting {@link MachineAuthContext} carries tenant + connector from
 * that row ONLY; any {@code tenantId} in the payload is checked against it
 * by controllers (loud 403 on mismatch, never silently trusted). A simple
 * per-connector token bucket bounds ingestion rate (429 + Retry-After).
 * Responses use the shared {@link ApiResponse} envelope and never echo the
 * presented token.
 */
public class ConnectorAuthFilter extends OncePerRequestFilter {

    public static final String DEVICE_PREFIX = "/api/v1/device";

    private static final int BURST_CAPACITY = 600;
    private static final long REFILL_PER_SECOND = 60L;

    private final ObjectProvider<BiometricConnectorService> connectorServiceProvider;
    private final ConnectorTokenService tokenService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public ConnectorAuthFilter(ObjectProvider<BiometricConnectorService> connectorServiceProvider,
                                ConnectorTokenService tokenService) {
        this.connectorServiceProvider = connectorServiceProvider;
        this.tokenService = tokenService;
    }

    /**
     * Direct-instantiation constructor for the API module, for the rare case
     * where the service bean is constructed by hand. Production wiring uses
     * the {@link ObjectProvider} constructor via a {@code FilterRegistrationBean}
     * in {@code AuthSecurityConfiguration}.
     */
    public ConnectorAuthFilter(BiometricConnectorService connectorService, ConnectorTokenService tokenService) {
        this(new ObjectProvider<>() {
            @Override
            public BiometricConnectorService getObject() {
                return connectorService;
            }

            @Override
            public BiometricConnectorService getObject(Object... args) {
                return connectorService;
            }

            @Override
            public BiometricConnectorService getIfAvailable() {
                return connectorService;
            }

            @Override
            public BiometricConnectorService getIfUnique() {
                return connectorService;
            }

            @Override
            public BiometricConnectorService getIfAvailable(java.util.function.Supplier<BiometricConnectorService> exceptionSupplier) {
                return connectorService;
            }

            @Override
            public java.util.stream.Stream<BiometricConnectorService> orderedStream() {
                return java.util.stream.Stream.of(connectorService);
            }
        }, tokenService);
    }

    private BiometricConnectorService connectorService() {
        return connectorServiceProvider.getIfAvailable();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !(uri.equals(DEVICE_PREFIX) || uri.startsWith(DEVICE_PREFIX + "/"));
    }

    protected void ensureConnectorServiceAvailable() {
        if (connectorService() == null) {
            throw new IllegalStateException("BiometricConnectorService bean is not available");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ensureConnectorServiceAvailable();
        String presented = ConnectorTokenService.extractBearerToken(
                request.getHeader("Authorization"), request.getHeader("X-Connector-Token"));
        if (presented == null || presented.isBlank()) {
            reject(response, 401, "UNAUTHORIZED", "Connector authentication is required.");
            return;
        }
        String hash = tokenService.hashToken(presented);
        BiometricConnector connector;
        try {
            connector = connectorService().authenticateByTokenHash(hash).orElse(null);
        } catch (RuntimeException ex) {
            reject(response, 401, "UNAUTHORIZED", "Connector authentication is required.");
            return;
        }
        if (connector == null) {
            reject(response, 401, "UNAUTHORIZED", "Connector authentication is required.");
            return;
        }
        if (!tryAcquire(connector.getId())) {
            response.setHeader("Retry-After", "1");
            reject(response, 429, "RATE_LIMITED", "Too many requests for this connector.");
            return;
        }
        MachineAuthContextHolder.set(MachineAuthContext.of(connector.getTenantId(), connector.getId()));
        MachineTenantContextHolder.set(connector.getTenantId(), connector.getId());
        request.setAttribute("machineContext", MachineAuthContext.of(connector.getTenantId(), connector.getId()));
        try {
            chain.doFilter(request, response);
        } finally {
            MachineTenantContextHolder.clear();
            MachineAuthContextHolder.clear();
        }
    }

    private boolean tryAcquire(String connectorId) {
        Bucket bucket = buckets.computeIfAbsent(connectorId, id -> new Bucket());
        return bucket.tryAcquire();
    }

    private void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), new ApiResponse<>(false, null, message, code));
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
